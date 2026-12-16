package com.minecraftcitiesnetwork.pollster.ui;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.pollster.config.MessageKeys;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.jetbrains.annotations.NotNull;

import java.util.function.Supplier;

/**
 * Dialog text styles. Each style is a MiniMessage template under {@code ui.style.*} with a
 * {@code <text>} tag, so server owners can recolour dialogs in messages.yml. String text is always
 * inserted unparsed, so player input cannot inject markup; staff text arrives as a component
 * already rendered by {@link StaffText}.
 */
public final class Style {

    /** Used for any key the configured container lacks, so a trimmed messages.yml still renders. */
    private static final MessageContainer DEFAULTS = new MessageContainer();

    static {
        DEFAULTS.setMessage(MessageKeys.UI_STYLE_TITLE, "<gold><bold><text>");
        DEFAULTS.setMessage(MessageKeys.UI_STYLE_DANGER, "<red><bold><text>");
        DEFAULTS.setMessage(MessageKeys.UI_STYLE_PRIMARY, "<green><bold><text>");
        DEFAULTS.setMessage(MessageKeys.UI_STYLE_EDIT, "<yellow><bold><text>");
        DEFAULTS.setMessage(MessageKeys.UI_STYLE_SECONDARY, "<gray><text>");
        DEFAULTS.setMessage(MessageKeys.UI_STYLE_LABEL, "<aqua><text>: <gray><value>");
        DEFAULTS.setMessage(MessageKeys.UI_STYLE_ERROR, "<red><text>");
        DEFAULTS.setMessage(MessageKeys.UI_BUTTON_CONFIRM, "Confirm");
        DEFAULTS.setMessage(MessageKeys.UI_BUTTON_CANCEL, "Cancel");
        DEFAULTS.setMessage(MessageKeys.UI_BUTTON_OK, "OK");
        DEFAULTS.setMessage(MessageKeys.UI_TITLE_ERROR, "Error");
        DEFAULTS.setMessage(MessageKeys.UI_LOADING, "Loading...");
    }

    // Read through a supplier so /pollster reload recolours dialogs without rebuilding every holder of a Style.
    private final Supplier<? extends MessageContainer> messages;

    public Style(@NotNull MessageContainer messages) {
        this(() -> messages);
    }

    /** A style that always renders with the container the supplier currently returns. */
    public Style(@NotNull Supplier<? extends MessageContainer> messages) {
        this.messages = messages;
    }

    public @NotNull Component title(@NotNull String text) {
        return render(MessageKeys.UI_STYLE_TITLE, text);
    }

    /** A title whose text is already a component (staff-written text rendered by {@link StaffText}). */
    public @NotNull Component title(@NotNull Component text) {
        return renderMarkup(MessageKeys.UI_STYLE_TITLE, text, Component.empty());
    }

    /** Destructive actions and confirmation titles. */
    public @NotNull Component danger(@NotNull String text) {
        return render(MessageKeys.UI_STYLE_DANGER, text);
    }

    public @NotNull Component primary(@NotNull String text) {
        return render(MessageKeys.UI_STYLE_PRIMARY, text);
    }

    /** Edit and navigation into a sub-screen. */
    public @NotNull Component edit(@NotNull String text) {
        return render(MessageKeys.UI_STYLE_EDIT, text);
    }

    /** Back, Close, Cancel, page controls. */
    public @NotNull Component secondary(@NotNull String text) {
        return render(MessageKeys.UI_STYLE_SECONDARY, text);
    }

    /** The OK button's label. */
    public @NotNull Component ok() {
        return secondary(word(MessageKeys.UI_BUTTON_OK));
    }

    /** The Cancel button's label. */
    public @NotNull Component cancel() {
        return secondary(word(MessageKeys.UI_BUTTON_CANCEL));
    }

    /** The editor's Back button label. */
    public @NotNull Component back() {
        return secondary(text(MessageKeys.EDITOR_COMMON_BACK));
    }

    public @NotNull Component label(@NotNull String text, @NotNull Component value) {
        return renderWith(MessageKeys.UI_STYLE_LABEL, text, value);
    }

    /** A label whose text is already a component (staff-written text rendered by {@link StaffText}). */
    public @NotNull Component label(@NotNull Component text, @NotNull Component value) {
        return renderMarkup(MessageKeys.UI_STYLE_LABEL, text, value);
    }

    public @NotNull Component error(@NotNull String text) {
        return render(MessageKeys.UI_STYLE_ERROR, text);
    }

    /**
     * A configurable word such as a button label, as plain text. It is fed back through the
     * styles above, which insert it unparsed, so only the style (not the label) carries markup.
     */
    public @NotNull String word(@NotNull String key) {
        return PlainTextComponentSerializer.plainText().serialize(source(key).messageFor(key));
    }

    /**
     * A message from messages.yml as plain text, for labels and titles that are then fed through
     * the styles above. Placeholders go in with {@link MessageContainer#value(String, String)} so
     * survey names and player input stay literal.
     */
    public @NotNull String text(@NotNull String key, @NotNull TagResolver... placeholders) {
        return this.messages.get().plaintextMessageFor(key, placeholders);
    }

    /** A message from messages.yml as written there, markup and all. */
    public @NotNull Component message(@NotNull String key) {
        return this.messages.get().messageFor(key);
    }

    /** Sent to a player who lacks the permission a screen needs. */
    public @NotNull Component noPermission() {
        return message(MessageKeys.ERRORS_NO_PERMISSION);
    }

    private @NotNull Component render(@NotNull String key, @NotNull String text) {
        return renderWith(key, text, Component.empty());
    }

    private @NotNull Component renderWith(@NotNull String key, @NotNull String text, @NotNull Component value) {
        return source(key).messageFor(key, MessageContainer.value("text", text), MessageContainer.markup("value", value));
    }

    private @NotNull Component renderMarkup(@NotNull String key, @NotNull Component text, @NotNull Component value) {
        return source(key).messageFor(key, MessageContainer.markup("text", text), MessageContainer.markup("value", value));
    }

    /** The live messages, or the built-in defaults when the live file lacks {@code key}, so a trimmed file still renders. */
    private @NotNull MessageContainer source(@NotNull String key) {
        MessageContainer current = this.messages.get();
        return current.miniMessageFormattedFor(key).equals(key) ? DEFAULTS : current;
    }
}
