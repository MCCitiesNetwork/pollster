package com.minecraftcitiesnetwork.pollster.api.text;

/** Character tests shared by the places that judge what a piece of text shows or does. */
public final class CodePoints {

    private CodePoints() {
    }

    /**
     * Whitespace in Unicode's wider sense (no-break and ideographic spaces, which
     * {@link Character#isWhitespace} alone misses) or a control character.
     */
    public static boolean isSpaceOrControl(int codePoint) {
        return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)
                || Character.isISOControl(codePoint);
    }

    /**
     * Whether the text shows nothing: only {@link #isInvisible} characters. Stricter than
     * {@link String#isBlank()}, which counts a no-break or zero-width space as content.
     */
    public static boolean isBlank(String text) {
        return text.codePoints().allMatch(CodePoints::isInvisible);
    }

    /**
     * {@code text} without the {@link #isInvisible} characters at either end: the trimming that
     * matches {@link #isBlank}, where {@link String#strip()} would keep a no-break or zero-width space.
     */
    public static String strip(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && isInvisible(text.codePointAt(start))) {
            start += Character.charCount(text.codePointAt(start));
        }
        while (end > start && isInvisible(text.codePointBefore(end))) {
            end -= Character.charCount(text.codePointBefore(end));
        }
        return text.substring(start, end);
    }

    /** Shows nothing: a space or control character, or a format character such as a zero-width space. */
    public static boolean isInvisible(int codePoint) {
        return isSpaceOrControl(codePoint) || Character.getType(codePoint) == Character.FORMAT;
    }
}
