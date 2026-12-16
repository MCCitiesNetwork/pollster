package com.minecraftcitiesnetwork.pollster.ui;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput;
import io.papermc.paper.registry.data.dialog.input.TextDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Turns a {@link Screen} into a Paper dialog and wires its buttons to {@link ScreenContext}. */
public final class DialogRenderer {

    /** Buttons on a screen the player keeps open stay usable for this long. */
    private static final Duration BUTTON_LIFETIME = Duration.ofMinutes(10);
    private static final int INPUT_WIDTH = 300;
    private static final int MULTILINE_LINES = 6;
    private static final int MULTILINE_HEIGHT = 100;
    /**
     * Put in front of every input key sent to the client. Paper keeps each button's callback id
     * under "id" in the click payload and the client writes input values over it, so an unprefixed
     * "id" input would stop every button on its screen from firing.
     */
    private static final String KEY_PREFIX = "in_";

    private final ClickCallback.Options clickOptions = ClickCallback.Options.builder()
            .uses(ClickCallback.UNLIMITED_USES)
            .lifetime(BUTTON_LIFETIME)
            .build();

    /** Shows {@code screen}, or its denied message if the player may not see it; see {@link Screen}. */
    public void show(@NotNull Player player, @NotNull Screen screen) {
        if (screen.admit(player)) {
            player.showDialog(render(screen, player));
        }
    }

    private @NotNull Dialog render(@NotNull Screen screen, @NotNull Player viewer) {
        List<DialogBody> body = new ArrayList<>();
        for (Component line : screen.body()) {
            body.add(DialogBody.plainMessage(line));
        }
        List<DialogInput> inputs = new ArrayList<>();
        for (Input input : screen.inputs()) {
            inputs.add(toDialogInput(input));
        }
        // Callbacks live for minutes, so they keep only the requirement, the inputs and the viewer's
        // id, not the whole screen or a Player that may have logged out.
        Screen.Requirement held = screen.requirement();
        UUID viewerId = viewer.getUniqueId();
        Map<String, Input> offered = new HashMap<>();
        screen.inputs().forEach(input -> offered.put(input.key(), input));
        List<ActionButton> buttons = new ArrayList<>();
        for (Button button : screen.buttons()) {
            ActionButton.Builder builder = ActionButton.builder(button.label())
                    .width(button.width())
                    .action(DialogAction.customClick((response, audience) -> clicker(viewerId, audience)
                            .ifPresent(player -> button.onClick().accept(new Context(player, response, held, offered))),
                            this.clickOptions));
            if (button.tooltip() != null) {
                builder.tooltip(button.tooltip());
            }
            buttons.add(builder.build());
        }

        DialogBase base = DialogBase.builder(screen.title())
                .canCloseWithEscape(screen.closeOnEscape())
                .afterAction(DialogBase.DialogAfterAction.CLOSE)
                .body(body)
                .inputs(inputs)
                .build();
        return Dialog.create(factory -> {
            var empty = factory.empty().base(base);
            if (buttons.isEmpty()) {
                // A screen with no buttons (loading) still needs a way out for the client.
                empty.type(DialogType.notice());
            } else {
                empty.type(DialogType.multiAction(buttons).columns(screen.columns()).build());
            }
        });
    }

    /**
     * Who a click acts for, if anyone. Paper runs a callback for whoever sends its id, so a dialog
     * shown to one player must not act for another who sends the same id.
     */
    static @NotNull Optional<Player> clicker(@NotNull UUID viewerId, @NotNull Audience sender) {
        if (!(sender instanceof Player player) || !viewerId.equals(player.getUniqueId())) {
            return Optional.empty();
        }
        return Optional.of(player);
    }

    /**
     * The value a screen sees for {@code key}: what the client sent, or null (not submitted) when
     * the input would not allow it. A modified client can send any text or option key; this is the
     * one place that holds it to what the dialog offered.
     */
    static @Nullable String submitted(@NotNull Map<String, Input> inputs, @NotNull String key, @Nullable String value) {
        Input input = inputs.get(key);
        return value == null || input == null || input.allows(value) ? value : null;
    }

    /** Like {@link #submitted}, for the number a slider sends. */
    static @Nullable Float submittedNumber(@NotNull Map<String, Input> inputs, @NotNull String key,
                                           @Nullable Float value) {
        Input input = inputs.get(key);
        return value == null || input == null || input.allows(value) ? value : null;
    }

    /** The key an input is sent to the client under; see {@link #KEY_PREFIX}. */
    static @NotNull String dialogKey(@NotNull String key) {
        return KEY_PREFIX + key;
    }

    private static @NotNull DialogInput toDialogInput(@NotNull Input input) {
        return switch (input) {
            case Input.TextInput t -> {
                TextDialogInput.Builder builder = DialogInput.text(dialogKey(t.key()), t.label())
                        .width(INPUT_WIDTH)
                        .initial(t.initial())
                        .maxLength(t.maxLength());
                if (t.multiline()) {
                    builder.multiline(TextDialogInput.MultilineOptions.create(MULTILINE_LINES, MULTILINE_HEIGHT));
                }
                yield builder.build();
            }
            case Input.BoolInput b -> DialogInput.bool(dialogKey(b.key()), b.label())
                    .initial(b.initial())
                    .onTrue("true")
                    .onFalse("false")
                    .build();
            case Input.ChoiceInput c -> {
                List<SingleOptionDialogInput.OptionEntry> entries = new ArrayList<>();
                for (Map.Entry<String, Component> option : c.options()) {
                    entries.add(SingleOptionDialogInput.OptionEntry.create(option.getKey(), option.getValue(),
                            option.getKey().equals(c.initialKey())));
                }
                yield DialogInput.singleOption(dialogKey(c.key()), c.label(), entries)
                        .width(INPUT_WIDTH)
                        .labelVisible(true)
                        .build();
            }
            case Input.RangeInput r -> DialogInput.numberRange(dialogKey(r.key()), r.label(), r.min(), r.max())
                    .width(INPUT_WIDTH)
                    .initial(r.initial())
                    .step(r.step())
                    .build();
        };
    }

    private final class Context implements ScreenContext {
        private final Player player;
        private final DialogResponseView response;
        /** The requirement of the screen whose button was clicked: what it opens inherits it. */
        private final Screen.@Nullable Requirement held;
        /** The screen's inputs by key, to hold each submitted value to what the dialog offered. */
        private final Map<String, Input> offered;

        private Context(Player player, DialogResponseView response, Screen.@Nullable Requirement held,
                        Map<String, Input> offered) {
            this.player = player;
            this.response = response;
            this.held = held;
            this.offered = offered;
        }

        @Override
        public @NotNull Player player() {
            return this.player;
        }

        @Override
        public @Nullable String text(@NotNull String key) {
            return this.response == null ? null : submitted(this.offered, key, this.response.getText(dialogKey(key)));
        }

        @Override
        public @Nullable Boolean bool(@NotNull String key) {
            return this.response == null ? null : this.response.getBoolean(dialogKey(key));
        }

        @Override
        public @Nullable Float number(@NotNull String key) {
            return this.response == null ? null
                    : submittedNumber(this.offered, key, this.response.getFloat(dialogKey(key)));
        }

        @Override
        public void open(@NotNull Screen screen) {
            show(this.player, screen.inheriting(this.held));
        }

        @Override
        public void close() {
            this.player.closeDialog();
        }
    }
}
