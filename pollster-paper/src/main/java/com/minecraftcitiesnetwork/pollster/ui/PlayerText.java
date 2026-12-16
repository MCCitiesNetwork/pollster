package com.minecraftcitiesnetwork.pollster.ui;

import org.jetbrains.annotations.NotNull;

import java.util.regex.Pattern;

/**
 * Prepares text typed by players for display: in the report admins read, and in the player's own
 * review so they see it as admins will. {@code Component.text} already keeps tags literal, but the
 * client still draws a line break as a new line and a section sign as a colour code, so an answer
 * could draw what looks like a second answer or a staff line.
 */
public final class PlayerText {

    /** Starts every line after the first, so a line an answer draws never looks like a list row. */
    private static final String CONTINUATION = "\n  ┆ ";
    private static final Pattern LINE_BREAK = Pattern.compile("\\R");

    private PlayerText() {
    }

    public static @NotNull String forDisplay(@NotNull String text) {
        // "&" is how staff already write colour codes, so the intent stays readable without acting.
        return LINE_BREAK.matcher(text.replace('§', '&')).replaceAll(CONTINUATION);
    }
}
