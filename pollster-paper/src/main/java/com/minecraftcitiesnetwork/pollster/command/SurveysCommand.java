package com.minecraftcitiesnetwork.pollster.command;

import com.minecraftcitiesnetwork.pollster.Permissions;
import com.minecraftcitiesnetwork.pollster.config.MessageKeys;
import com.minecraftcitiesnetwork.pollster.config.Messages;
import com.minecraftcitiesnetwork.pollster.ui.player.PlayerFlow;
import org.bukkit.entity.Player;
import org.incendo.cloud.Command;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.paper.util.sender.Source;
import org.jetbrains.annotations.NotNull;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** {@code /surveys} (alias {@code /survey}) and {@code /surveys resume}, for players with pollster.use. */
public record SurveysCommand(@NotNull PlayerFlow flow, @NotNull Supplier<Messages> messages) {

    public void register(@NotNull CommandManager<Source> manager) {
        Command.Builder<Source> root = manager.commandBuilder("surveys", "survey")
                .permission(Permissions.USE);
        manager.command(root.handler(ctx -> asPlayer(ctx, this.flow::openList)));
        manager.command(root.literal("resume").handler(ctx -> asPlayer(ctx, this.flow::resume)));
    }

    private void asPlayer(@NotNull CommandContext<Source> ctx, @NotNull Consumer<Player> action) {
        PlayerOnly.run(ctx.sender().source(), this.messages.get(), MessageKeys.SURVEY_PLAYER_ONLY, action);
    }
}
