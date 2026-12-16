package com.minecraftcitiesnetwork.pollster.rewards;

import com.minecraftcitiesnetwork.pollster.api.model.Reward;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.text.CodePoints;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.title.Title;
import org.bukkit.Server;
import org.bukkit.entity.Player;

/** Runs a survey's rewards for a player. Call on the main thread, once, after the response is saved. */
public final class RewardRunner {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(player|survey)}");

    private final Server server;
    private final Logger log;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();

    public RewardRunner(Server server, Logger log) {
        this.server = server;
        this.log = log;
    }

    public void run(Player player, SurveyDefinition survey) {
        for (Reward reward : survey.rewards()) {
            // One failing reward must not stop the ones after it.
            try {
                apply(reward, player, survey);
            } catch (RuntimeException e) {
                this.log.log(Level.SEVERE, "Reward " + reward + " failed for survey '"
                        + survey.id() + "' and player " + player.getName(), e);
            }
        }
    }

    private void apply(Reward reward, Player player, SurveyDefinition survey) {
        switch (reward) {
            case Reward.CommandReward r -> commandFor(r.command(), player, survey)
                    .ifPresent(command -> this.server.dispatchCommand(this.server.getConsoleSender(), command));
            case Reward.PlayerCommandReward r -> commandFor(r.command(), player, survey)
                    .ifPresent(command -> this.server.dispatchCommand(player, command));
            case Reward.MessageReward r -> player.sendMessage(parse(r.miniMessage(), player, survey));
            case Reward.BroadcastReward r -> this.server.broadcast(parse(r.miniMessage(), player, survey));
            case Reward.TitleReward r -> player.showTitle(Title.title(
                    parse(r.title(), player, survey),
                    // A missing subtitle is legal in a survey file; show an empty one rather than fail.
                    r.subtitle() == null || r.subtitle().isBlank()
                            ? Component.empty() : parse(r.subtitle(), player, survey)));
        }
    }

    /**
     * The command with its placeholders filled in, or empty when the player's name cannot go into it
     * without changing it. Online-mode names are
     * always safe, but an offline-mode or proxied server takes the name the client sends, and
     * {@code give {player} diamond} run as the console must not become {@code give @a diamond}.
     * Only what changes a command is refused (whitespace, a leading {@code @}, control characters),
     * so Floodgate's Bedrock names, which start with a prefix such as {@code .}, still get rewards.
     */
    private Optional<String> commandFor(String template, Player player, SurveyDefinition survey) {
        String name = player.getName();
        if (!template.contains("{player}") || isCommandSafe(name)) {
            // One pass, so a {survey} inside the name is never filled in after the name was checked.
            return Optional.of(PLACEHOLDER.matcher(template).replaceAll(m -> Matcher.quoteReplacement(
                    m.group(1).equals("player") ? name : survey.name())));
        }
        this.log.warning("Skipped reward command \"" + template + "\" of survey '" + survey.id()
                + "' for player " + player.getUniqueId() + ": their name \"" + name.replaceAll("\\p{Cntrl}", "?")
                + "\" would change the command.");
        return Optional.empty();
    }

    static boolean isCommandSafe(String name) {
        if (name.isEmpty() || name.startsWith("@")) {
            return false;
        }
        return name.codePoints().noneMatch(CodePoints::isSpaceOrControl);
    }

    // Names go in as unparsed placeholders so "<red>" in a survey name shows literally.
    private Component parse(String template, Player player, SurveyDefinition survey) {
        String rewritten = template.replace("{player}", "<player>").replace("{survey}", "<survey>");
        return this.miniMessage.deserialize(rewritten, TagResolver.resolver(
                Placeholder.unparsed("player", player.getName()),
                Placeholder.unparsed("survey", survey.name())));
    }
}
