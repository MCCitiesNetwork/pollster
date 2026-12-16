package com.minecraftcitiesnetwork.pollster.api.text;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CodePointsTest {

    @ParameterizedTest
    @ValueSource(ints = {' ', '\t', '\n', 0x00A0, 0x3000, 0x2007, 0x0000, 0x007F, 0x009F})
    void spacesAndControlCharactersAreSpaceOrControl(int c) {
        Assertions.assertTrue(CodePoints.isSpaceOrControl(c));
    }

    @ParameterizedTest
    @ValueSource(ints = {'a', '.', '*', '_', '@', 0x200B})
    void visibleAndFormatCharactersAreNot(int c) {
        Assertions.assertFalse(CodePoints.isSpaceOrControl(c));
    }

    @ParameterizedTest
    @ValueSource(ints = {' ', 0x3000, 0x0000, 0x200B, 0x200D, 0xFEFF})
    void spacesControlsAndFormatCharactersAreInvisible(int c) {
        Assertions.assertTrue(CodePoints.isInvisible(c));
    }

    @Test
    void stripDropsInvisibleEdgesOnly() {
        Assertions.assertEquals("a b", CodePoints.strip("\u00A0\u200B a b \u3000\uFEFF"));
        Assertions.assertEquals("a\u200Db", CodePoints.strip("a\u200Db"));
        Assertions.assertEquals("", CodePoints.strip("\u200B\u00A0"));
    }

    @ParameterizedTest
    @ValueSource(ints = {'a', '.', '@', 0x00E9})
    void visibleCharactersAreNotInvisible(int c) {
        Assertions.assertFalse(CodePoints.isInvisible(c));
    }
}
