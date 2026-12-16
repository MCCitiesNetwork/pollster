package com.minecraftcitiesnetwork.pollster.ui;

import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

class InputTest {

    // A modified client can send any value for any input; only what the dialog offered counts.

    @Test
    void aTextInputAllowsTextUpToItsMaximumAndNoLonger() {
        Input text = new Input.TextInput("name", Component.text("Name"), "", 5, false);

        Assertions.assertTrue(text.allows("abcde"));
        Assertions.assertFalse(text.allows("abcdef"));
    }

    @Test
    void onlyAMultilineTextInputAllowsLineBreaks() {
        // The game's single-line box cannot produce a line break, even from its starting text.
        Input single = new Input.TextInput("name", Component.text("Name"), "", 20, false);
        Input multi = new Input.TextInput("text", Component.text("Text"), "", 20, true);

        Assertions.assertFalse(single.allows("a\nb"));
        Assertions.assertFalse(single.allows("a\rb"));
        Assertions.assertTrue(multi.allows("a\nb"));
    }

    @Test
    void aTextInputWhoseStartingTextIsLongerAllowsThatLength() {
        // maxLength grew to fit the starting text, so sending it back unchanged is allowed.
        Input text = new Input.TextInput("name", Component.text("Name"), "abcdefgh", 5, false);

        Assertions.assertTrue(text.allows("abcdefgh"));
    }

    @Test
    void aChoiceInputAllowsOnlyTheKeysItOffered() {
        Input choice = new Input.ChoiceInput("type", Component.text("Type"),
                List.of(Map.entry("message", Component.text("Message"))), "message");

        Assertions.assertTrue(choice.allows("message"));
        Assertions.assertFalse(choice.allows("command"));
    }

    @Test
    void aRangeInputAllowsOnlyNumbersWithinItsRange() {
        Input range = new Input.RangeInput("max", Component.text("Max"), 0, 4, 1, 2);

        Assertions.assertTrue(range.allows(0f));
        Assertions.assertTrue(range.allows(4f));
        Assertions.assertFalse(range.allows(5f));
        Assertions.assertFalse(range.allows(-1f));
        Assertions.assertFalse(range.allows(Float.NaN));
    }
}
