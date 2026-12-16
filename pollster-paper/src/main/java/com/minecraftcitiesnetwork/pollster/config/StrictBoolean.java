package com.minecraftcitiesnetwork.pollster.config;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;
import org.spongepowered.configurate.serialize.TypeSerializer;

import java.lang.reflect.Type;
import java.util.Locale;

/**
 * Reads true or false from YAML the same way in settings and survey files: a YAML boolean or one of
 * the words true/yes/on and false/no/off. Configurate alone would read any number but 0 as true.
 */
public final class StrictBoolean {

    /**
     * The same rule for Configurate's object mapper, so a settings record reads exactly what
     * {@link #read} accepts (Configurate's own reader has no on/off and takes 1 and 0).
     */
    public static final TypeSerializer<Boolean> SERIALIZER = new TypeSerializer<>() {
        @Override
        public Boolean deserialize(@NotNull Type type, @NotNull ConfigurationNode node) throws SerializationException {
            Boolean value = read(node);
            if (value == null) {
                throw new SerializationException(node, type, "expected true or false, not '" + node.raw() + "'");
            }
            return value;
        }

        @Override
        public void serialize(@NotNull Type type, @Nullable Boolean value, @NotNull ConfigurationNode node)
                throws SerializationException {
            node.raw(value);
        }
    };

    private StrictBoolean() {
    }

    /** The value, or null when the node holds anything else (a number, other text, a section or list). */
    public static @Nullable Boolean read(@NotNull ConfigurationNode node) {
        if (node.isMap() || node.isList()) {
            return null;
        }
        Object raw = node.raw();
        if (raw instanceof Boolean b) {
            return b;
        }
        return switch (String.valueOf(raw).trim().toLowerCase(Locale.ROOT)) {
            case "true", "yes", "on" -> Boolean.TRUE;
            case "false", "no", "off" -> Boolean.FALSE;
            default -> null;
        };
    }
}
