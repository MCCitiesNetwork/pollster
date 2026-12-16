package com.minecraftcitiesnetwork.pollster.ui;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNotEquals;

class DialogRendererTest {

    @Test
    void dialogKey_neverEqualsThePayloadKeyOfPaperClickCallbacks() {
        // Paper keeps each button's callback id under "id"; an input sent as "id" would overwrite it.
        assertNotEquals("id", DialogRenderer.dialogKey("id"));
    }

    @Test
    void clicker_isTheViewerWhenTheViewerClicks() {
        Player viewer = player();

        Assertions.assertEquals(Optional.of(viewer), DialogRenderer.clicker(viewer.getUniqueId(), viewer));
    }

    @Test
    void clicker_isTheSenderAfterTheViewerRelogs() {
        // A relog makes a new Player object with the same id; the click acts for that live one.
        UUID id = UUID.randomUUID();
        Player after = Mockito.mock(Player.class);
        Mockito.when(after.getUniqueId()).thenReturn(id);

        Assertions.assertEquals(Optional.of(after), DialogRenderer.clicker(id, after));
    }

    @Test
    void clicker_isNobodyWhenAnotherPlayerSendsTheViewersCallback() {
        // Paper does not tie a callback to a player: whoever sends its id runs it.
        Assertions.assertEquals(Optional.empty(), DialogRenderer.clicker(player().getUniqueId(), player()));
    }

    @Test
    void clicker_isNobodyWhenTheSenderIsNotAPlayer() {
        Assertions.assertEquals(Optional.empty(), DialogRenderer.clicker(player().getUniqueId(), Audience.empty()));
    }

    private static Player player() {
        Player player = Mockito.mock(Player.class);
        Mockito.when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        return player;
    }

    @Test
    void submittedText_dropsAValueItsInputDoesNotAllow() {
        Map<String, Input> inputs = Map.of("name", new Input.TextInput("name", Component.text("Name"), "", 3, false));

        Assertions.assertEquals("abc", DialogRenderer.submitted(inputs, "name", "abc"));
        Assertions.assertNull(DialogRenderer.submitted(inputs, "name", "abcd"));
        Assertions.assertNull(DialogRenderer.submitted(inputs, "name", null));
        // A key the screen has no input for is passed on as sent; the screen never asks for it.
        Assertions.assertEquals("x", DialogRenderer.submitted(inputs, "other", "x"));
    }

    @Test
    void submittedNumber_dropsANumberItsInputDoesNotAllow() {
        Map<String, Input> inputs = Map.of("max", new Input.RangeInput("max", Component.text("Max"), 0, 4, 1, 2));

        Assertions.assertEquals(3f, DialogRenderer.submittedNumber(inputs, "max", 3f));
        Assertions.assertNull(DialogRenderer.submittedNumber(inputs, "max", 9f));
        Assertions.assertNull(DialogRenderer.submittedNumber(inputs, "max", Float.NaN));
        Assertions.assertNull(DialogRenderer.submittedNumber(inputs, "max", null));
    }
}
