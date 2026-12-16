package com.minecraftcitiesnetwork.pollster.ui;

import org.bukkit.entity.Player;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class ScreenContextTest {

    @Test
    void strippedTextDropsInvisibleEdgesNotJustWhitespace() {
        // The same rule as CodePoints.isBlank: a no-break or zero-width space at an edge is nothing.
        ScreenContext ctx = new FakeScreenContext(Mockito.mock(Player.class)).text("name", "\u00A0 Town poll\u200B");

        Assertions.assertEquals("Town poll", ctx.strippedText("name"));
        Assertions.assertEquals("", ctx.strippedText("missing"));
    }
}
