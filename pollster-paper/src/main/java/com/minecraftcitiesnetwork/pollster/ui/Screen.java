package com.minecraftcitiesnetwork.pollster.ui;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * One dialog. A screen may carry a {@link Requirement}: the permission needed to see it and press
 * its buttons. Paper keeps a dialog's buttons for minutes and does not tie them to how the dialog was
 * reached, so the requirement is checked on every click, again when the screen is shown, and is
 * passed on to whatever a click opens that declares none of its own (see {@link #inheriting}).
 */
public record Screen(@NotNull Component title, @NotNull List<Component> body, @NotNull List<Input> inputs,
                     @NotNull List<Button> buttons, int columns, boolean closeOnEscape,
                     @Nullable Requirement requirement) {

    /**
     * A permission, and what a player without it is told. The message is read when it is sent, so
     * a reloaded messages.yml applies to dialogs already open.
     */
    public record Requirement(@NotNull String permission, @NotNull Supplier<Component> denied) {

        /** True if the player holds the permission; otherwise tells them so, closes their dialog and returns false. */
        public boolean admit(@NotNull Player player) {
            if (player.hasPermission(this.permission)) {
                return true;
            }
            player.sendMessage(this.denied.get());
            player.closeDialog();
            return false;
        }
    }

    public Screen {
        body = List.copyOf(body);
        inputs = List.copyOf(inputs);
        buttons = List.copyOf(buttons);
        columns = Math.max(1, columns);
    }

    public static @NotNull Builder builder(@NotNull Component title) {
        return new Builder(title);
    }

    /** True if {@code player} may see this screen; otherwise they are refused (see {@link Requirement#admit}). */
    public boolean admit(@NotNull Player player) {
        return this.requirement == null || this.requirement.admit(player);
    }

    /** A copy held to {@code requirement}: each button checks it when clicked. */
    public @NotNull Screen requiring(@NotNull Requirement requirement) {
        return new Screen(this.title, this.body, this.inputs, guarded(this.buttons, requirement), this.columns,
                this.closeOnEscape, requirement);
    }

    /**
     * This screen as opened by a click on a screen held to {@code from}: unchanged if it declares its
     * own requirement or there is none to pass on, otherwise held to {@code from}. So a confirm or
     * error screen opened from the editor needs the editor's permission without saying so.
     */
    public @NotNull Screen inheriting(@Nullable Requirement from) {
        return this.requirement != null || from == null ? this : requiring(from);
    }

    private static List<Button> guarded(List<Button> buttons, Requirement requirement) {
        List<Button> guarded = new ArrayList<>(buttons.size());
        for (Button button : buttons) {
            guarded.add(new Button(button.label(), button.tooltip(), button.width(), ctx -> {
                if (requirement.admit(ctx.player())) {
                    button.onClick().accept(ctx);
                }
            }));
        }
        return guarded;
    }

    public static final class Builder {
        private final Component title;
        private final List<Component> body = new ArrayList<>();
        private final List<Input> inputs = new ArrayList<>();
        private final List<Button> buttons = new ArrayList<>();
        private int columns = 1;
        private boolean closeOnEscape = true;
        private @Nullable Requirement requirement;

        private Builder(Component title) {
            this.title = title;
        }

        public @NotNull Builder body(@NotNull Component line) {
            this.body.add(line);
            return this;
        }

        /** Adds {@code line} when there is one: the inline error a screen was reopened with. */
        public @NotNull Builder bodyIfPresent(@Nullable Component line) {
            if (line != null) {
                this.body.add(line);
            }
            return this;
        }

        public @NotNull Builder input(@NotNull Input input) {
            this.inputs.add(input);
            return this;
        }

        public @NotNull Builder button(@NotNull Button button) {
            this.buttons.add(button);
            return this;
        }

        public @NotNull Builder columns(int columns) {
            this.columns = columns;
            return this;
        }

        public @NotNull Builder closeOnEscape(boolean closeOnEscape) {
            this.closeOnEscape = closeOnEscape;
            return this;
        }

        /** The built screen needs {@code requirement}; see {@link Screen#requiring}. */
        public @NotNull Builder requiring(@NotNull Requirement requirement) {
            this.requirement = requirement;
            return this;
        }

        public @NotNull Screen build() {
            List<Button> buttons = this.requirement == null ? this.buttons : guarded(this.buttons, this.requirement);
            return new Screen(this.title, this.body, this.inputs, buttons, this.columns, this.closeOnEscape,
                    this.requirement);
        }
    }
}
