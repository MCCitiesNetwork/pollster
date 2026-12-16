package com.minecraftcitiesnetwork.pollster.ui;

import com.minecraftcitiesnetwork.pollster.config.MessageKeys;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.function.Consumer;

/** The shared screens: confirmation, error and loading. */
public final class Screens {

    private Screens() {
    }

    /** A Confirm / Cancel prompt with a red title, for destructive or irreversible actions. */
    public static @NotNull Screen confirm(@NotNull Style style, @NotNull String title, @NotNull Component message,
                                          @NotNull Consumer<ScreenContext> onConfirm,
                                          @NotNull Consumer<ScreenContext> onCancel) {
        return Screen.builder(style.danger(title))
                .body(message)
                .button(Button.of(style.primary(style.word(MessageKeys.UI_BUTTON_CONFIRM)), onConfirm))
                .button(Button.of(style.cancel(), onCancel))
                .columns(2)
                .build();
    }

    /** An error message, styled as one, with optional detail bullets and an OK button. */
    public static @NotNull Screen error(@NotNull Style style, @NotNull String message,
                                        @NotNull List<Component> details,
                                        @NotNull Consumer<ScreenContext> onOk) {
        return error(style, style.error(message), details, onOk);
    }

    public static @NotNull Screen error(@NotNull Style style, @NotNull Component message,
                                        @NotNull List<Component> details,
                                        @NotNull Consumer<ScreenContext> onOk) {
        Screen.Builder builder = Screen.builder(style.danger(style.word(MessageKeys.UI_TITLE_ERROR))).body(message);
        for (Component detail : details) {
            builder.body(Component.text("• ", NamedTextColor.GRAY)
                    .append(detail.colorIfAbsent(NamedTextColor.GRAY)));
        }
        return builder.button(Button.of(style.ok(), onOk)).build();
    }

    /** A notice with no buttons, shown while a database call runs. */
    public static @NotNull Screen loading(@NotNull Style style, @NotNull String title) {
        return loading(style.title(title), Component.text(style.word(MessageKeys.UI_LOADING), NamedTextColor.GRAY));
    }

    /** A loading screen that says what it is waiting for. */
    public static @NotNull Screen loading(@NotNull Component title, @NotNull Component message) {
        return Screen.builder(title).body(message).build();
    }
}
