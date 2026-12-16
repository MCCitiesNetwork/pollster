package com.minecraftcitiesnetwork.pollster.ui;

import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** A form field on a {@link Screen}. Values come back through {@link ScreenContext} by key. */
public sealed interface Input permits Input.TextInput, Input.BoolInput, Input.ChoiceInput, Input.RangeInput {

    /** Paper refuses any other dialog input key when the dialog is built. */
    Pattern VALID_KEY = Pattern.compile("[a-zA-Z0-9_]+");

    @NotNull String key();

    private static void requireValidKey(@NotNull String key) {
        if (!VALID_KEY.matcher(key).matches()) {
            throw new IllegalArgumentException("Input key \"" + key + "\" must use only letters, digits and underscores");
        }
    }

    @NotNull Component label();

    /** Whether {@code value}, as a client sent it for this input, is one the dialog could have produced. */
    default boolean allows(@NotNull String value) {
        return true;
    }

    /** Whether {@code value}, as a client sent it for this input, is a number the dialog could have produced. */
    default boolean allows(float value) {
        return true;
    }

    /**
     * {@code maxLength} grows to fit {@code initial}: Paper refuses to build an input whose starting
     * text is longer than its maximum, and the dialog then never opens. The client is not trusted to
     * keep to it: {@link DialogRenderer} drops longer text, and a line break in a single-line input,
     * before a screen sees it.
     */
    record TextInput(@NotNull String key, @NotNull Component label, @NotNull String initial,
                     int maxLength, boolean multiline) implements Input {
        public TextInput {
            Input.requireValidKey(key);
            maxLength = Math.max(maxLength, initial.length());
        }

        @Override
        public boolean allows(@NotNull String value) {
            return value.length() <= this.maxLength
                    && (this.multiline || value.indexOf('\n') < 0 && value.indexOf('\r') < 0);
        }
    }

    record BoolInput(@NotNull String key, @NotNull Component label, boolean initial) implements Input {
        public BoolInput {
            Input.requireValidKey(key);
        }
    }

    /**
     * Pick one option; the value returned for the key is the chosen option key. A key the dialog
     * did not offer is dropped by {@link DialogRenderer} before a screen sees it.
     */
    record ChoiceInput(@NotNull String key, @NotNull Component label,
                       @NotNull List<Map.Entry<String, Component>> options,
                       @NotNull String initialKey) implements Input {
        public ChoiceInput {
            Input.requireValidKey(key);
            options = List.copyOf(options);
        }

        @Override
        public boolean allows(@NotNull String value) {
            return this.options.stream().anyMatch(option -> option.getKey().equals(value));
        }
    }

    /** A slider. A number outside {@code min..max} is dropped by {@link DialogRenderer} before a screen sees it. */
    record RangeInput(@NotNull String key, @NotNull Component label, float min, float max,
                      float step, float initial) implements Input {
        public RangeInput {
            Input.requireValidKey(key);
        }

        @Override
        public boolean allows(float value) {
            return value >= this.min && value <= this.max; // false for NaN too
        }
    }
}
