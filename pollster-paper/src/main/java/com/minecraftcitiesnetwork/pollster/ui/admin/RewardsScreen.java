package com.minecraftcitiesnetwork.pollster.ui.admin;

import com.minecraftcitiesnetwork.pollster.api.model.Reward;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.text.CodePoints;
import com.minecraftcitiesnetwork.pollster.store.SurveyFileCodec;
import com.minecraftcitiesnetwork.pollster.ui.Button;
import com.minecraftcitiesnetwork.pollster.ui.Input;
import com.minecraftcitiesnetwork.pollster.ui.Screen;
import com.minecraftcitiesnetwork.pollster.ui.ScreenContext;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

import static com.minecraftcitiesnetwork.pollster.config.MessageKeys.*;
import static com.minecraftcitiesnetwork.pollster.ui.admin.AdminSupport.t;
import static com.minecraftcitiesnetwork.pollster.ui.admin.AdminSupport.v;

/** The rewards run after a response is saved. Editable while the survey is a draft or open. */
public final class RewardsScreen {

    private static final int VALUE_MAX = 300;

    private RewardsScreen() {
    }

    public static @NotNull Screen create(@NotNull AdminUi ui, @NotNull SurveyDefinition s) {
        boolean editable = s.status().settingsEditable();
        Screen.Builder b = AdminSupport.screen(ui, t(ui, EDITOR_REWARDS_TITLE, v("name", AdminSupport.staffLine(s.name(), 30))));
        if (s.rewards().isEmpty()) {
            b.body(Component.text(t(ui, EDITOR_REWARDS_NONE), NamedTextColor.GRAY));
        }
        List<Reward> rewards = s.rewards();
        for (int i = 0; i < rewards.size(); i++) {
            int index = i;
            Reward reward = rewards.get(i);
            // Reward text is shown as plain text so a MiniMessage line is not rendered in the editor.
            b.body(Component.text((i + 1) + ". [" + SurveyFileCodec.rewardType(reward) + "] " + summary(reward),
                    NamedTextColor.GRAY));
            if (editable) {
                b.button(AdminSupport.wide(ui.style().danger(t(ui, EDITOR_REWARDS_REMOVE, v("number", i + 1))), ctx -> remove(ui, ctx, s.id(), index, reward)));
            }
        }
        if (editable) {
            b.button(AdminSupport.wide(ui.style().primary(t(ui, EDITOR_REWARDS_ADD)), ctx -> ctx.open(add(ui, s))));
        } else {
            b.body(Component.text(t(ui, EDITOR_REWARDS_CLOSED_NOTE), NamedTextColor.GRAY));
        }
        b.button(AdminSupport.wide(ui.style().back(), ctx -> HubScreen.open(ui, ctx, s.id())));
        return b.build();
    }

    public static @NotNull Screen add(@NotNull AdminUi ui, @NotNull SurveyDefinition s) {
        return add(ui, s, null);
    }

    private static Screen add(AdminUi ui, SurveyDefinition s, @Nullable Component error) {
        return AdminSupport.screen(ui, t(ui, EDITOR_REWARDS_ADD))
                .body(Component.text(t(ui, EDITOR_REWARDS_HINT), NamedTextColor.GRAY))
                .bodyIfPresent(error)
                .input(new Input.ChoiceInput("type", Component.text(t(ui, EDITOR_LABEL_TYPE)), List.of(
                        Map.entry(SurveyFileCodec.REWARD_COMMAND, Component.text(t(ui, EDITOR_REWARDS_TYPE_COMMAND))),
                        Map.entry(SurveyFileCodec.REWARD_PLAYER_COMMAND, Component.text(t(ui, EDITOR_REWARDS_TYPE_PLAYER_COMMAND))),
                        Map.entry(SurveyFileCodec.REWARD_MESSAGE, Component.text(t(ui, EDITOR_REWARDS_TYPE_MESSAGE))),
                        Map.entry(SurveyFileCodec.REWARD_TITLE, Component.text(t(ui, EDITOR_REWARDS_TYPE_TITLE))),
                        Map.entry(SurveyFileCodec.REWARD_BROADCAST, Component.text(t(ui, EDITOR_REWARDS_TYPE_BROADCAST)))), SurveyFileCodec.REWARD_COMMAND))
                .input(new Input.TextInput("value", Component.text(t(ui, EDITOR_REWARDS_VALUE_INPUT)), "", VALUE_MAX, false))
                .button(Button.of(ui.style().primary(t(ui, EDITOR_REWARDS_ADD_SUBMIT)), ctx -> {
                    String value = ctx.strippedText("value");
                    if (value.isEmpty()) {
                        ctx.open(add(ui, s, ui.style().error(t(ui, EDITOR_REWARDS_VALUE_REQUIRED))));
                        return;
                    }
                    Reward reward = build(ctx.text("type"), value);
                    if (reward == null) {
                        ctx.open(add(ui, s, ui.style().error(t(ui, EDITOR_REWARDS_UNKNOWN_TYPE))));
                        return;
                    }
                    save(ui, ctx, s.id(), current -> {
                        List<Reward> rewards = new ArrayList<>(current.rewards());
                        rewards.add(reward);
                        return current.withRewards(rewards);
                    }, failure -> ctx.open(add(ui, s, AdminSupport.reason(ui, failure))));
                }))
                .button(Button.of(ui.style().cancel(), ctx -> ctx.open(create(ui, s))))
                .columns(2)
                .build();
    }

    /**
     * Null when no type came back. DialogRenderer already drops a type the dialog did not offer; a
     * forged one must never fall back to a console command.
     */
    private static @Nullable Reward build(@Nullable String type, String value) {
        return switch (type) {
            case SurveyFileCodec.REWARD_COMMAND -> new Reward.CommandReward(value);
            case SurveyFileCodec.REWARD_PLAYER_COMMAND -> new Reward.PlayerCommandReward(value);
            case SurveyFileCodec.REWARD_MESSAGE -> new Reward.MessageReward(value);
            case SurveyFileCodec.REWARD_BROADCAST -> new Reward.BroadcastReward(value);
            case SurveyFileCodec.REWARD_TITLE -> {
                int bar = value.indexOf('|');
                yield bar < 0 ? new Reward.TitleReward(value, "")
                        : new Reward.TitleReward(CodePoints.strip(value.substring(0, bar)), CodePoints.strip(value.substring(bar + 1)));
            }
            case null, default -> null;
        };
    }

    /**
     * Removes the reward this button was shown for. The file may have changed since the screen was
     * built (another admin, or a replayed button), so the position is only trusted when the reward
     * there is still the one shown; otherwise the first equal reward goes, or nothing does.
     */
    private static void remove(AdminUi ui, ScreenContext ctx, String id, int index, Reward shown) {
        save(ui, ctx, id, current -> {
            List<Reward> rewards = new ArrayList<>(current.rewards());
            if (index < rewards.size() && rewards.get(index).equals(shown)) {
                rewards.remove(index);
            } else {
                rewards.remove(shown);
            }
            return current.withRewards(rewards);
        }, error -> ctx.open(AdminSupport.failure(ui, error, c -> openFresh(ui, c, id))));
    }

    /**
     * Applies the change to the survey as it is in the file now, then shows the updated rewards list.
     * The service refuses a closed survey, and {@code onFail} shows why.
     */
    private static void save(AdminUi ui, ScreenContext ctx, String id,
                             UnaryOperator<SurveyDefinition> change,
                             Consumer<Throwable> onFail) {
        AdminSupport.withSurvey(ui, ctx, id, current -> AdminSupport.act(ui, ctx,
                () -> ui.service().save(change.apply(current)), onFail, ignored -> openFresh(ui, ctx, id)));
    }

    private static void openFresh(AdminUi ui, ScreenContext ctx, String id) {
        AdminSupport.withSurvey(ui, ctx, id, fresh -> ctx.open(create(ui, fresh)));
    }

    private static String summary(Reward reward) {
        return switch (reward) {
            case Reward.CommandReward r -> r.command();
            case Reward.PlayerCommandReward r -> r.command();
            case Reward.MessageReward r -> r.miniMessage();
            case Reward.TitleReward r -> r.subtitle().isEmpty() ? r.title() : r.title() + " | " + r.subtitle();
            case Reward.BroadcastReward r -> r.miniMessage();
        };
    }
}
