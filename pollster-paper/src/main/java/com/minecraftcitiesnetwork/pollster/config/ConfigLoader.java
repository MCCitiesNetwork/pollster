package com.minecraftcitiesnetwork.pollster.config;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.ComponentSerializer;
import com.minecraftcitiesnetwork.pluginInfrastructure.util.DurationParserUtil;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;
import org.spongepowered.configurate.serialize.TypeSerializer;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Objects;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Loads the plugin's YAML files. A missing live file is copied from the bundled resource, the
 * bundled defaults are merged underneath whatever the admin wrote (so new keys appear after an
 * upgrade), and a pristine, commented copy is refreshed under {@code defaults/}.
 */
public final class ConfigLoader {

    /** Zero in any unit; {@code DurationParserUtil} rejects it but a repeat of {@code 0s} is meaningful. */
    private static final Pattern ZERO_DURATION =
            Pattern.compile("(?i)(0+(s|m|min|h|hr|d|w|wk))+");

    private final Path dataFolder;
    private final ClassLoader resources;
    private final Logger log;

    public ConfigLoader(Path dataFolder, ClassLoader resources, Logger log) {
        this.dataFolder = Objects.requireNonNull(dataFolder, "dataFolder");
        this.resources = Objects.requireNonNull(resources, "resources");
        this.log = Objects.requireNonNull(log, "log");
    }

    /** Loads {@code fileName} (for example {@code settings.yml}) into {@code type}. */
    public <T> T load(String fileName, Class<T> type) throws ConfigurateException {
        ConfigurationNode root = loadNode(fileName, true);
        T value = root.get(type);
        if (value == null) {
            throw new ConfigurateException(root, "Could not read " + fileName + " as " + type.getSimpleName());
        }
        return value;
    }

    /** Loads {@code messages.yml} into a fresh {@link Messages}. */
    public Messages loadMessages() throws ConfigurateException {
        Messages messages = new Messages();
        // Messages are all text: a blanked message gets its shipped wording back, as before.
        messages.load(loadNode("messages.yml", false));
        return messages;
    }

    /** {@code typed}: keeps values written as "" and repairs values of the wrong type. */
    private ConfigurationNode loadNode(String fileName, boolean typed) throws ConfigurateException {
        try {
            Files.createDirectories(this.dataFolder.resolve("defaults"));
            String baseName = fileName.endsWith(".yml")
                    ? fileName.substring(0, fileName.length() - 4) : fileName;
            // The pristine copy is always refreshed so admins can diff against the shipped file.
            copyResource(fileName, this.dataFolder.resolve("defaults").resolve("default-" + baseName + ".yml"), true);
            Path live = this.dataFolder.resolve(fileName);
            copyResource(fileName, live, false);

            YamlConfigurationLoader liveLoader = yamlLoader().path(live).build();
            ConfigurationNode root = liveLoader.load();
            try (InputStream in = this.resources.getResourceAsStream(fileName)) {
                if (in != null) {
                    ConfigurationNode defaults = yamlLoader()
                            .source(() -> new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)))
                            .build().load();
                    // Saving drops the admin's comments, so a file that needed nothing is left alone.
                    if (merge(root, defaults, typed)) {
                        liveLoader.save(root);
                    }
                }
            }
            return root;
        } catch (IOException ex) {
            throw new ConfigurateException(ex);
        }
    }

    /**
     * Fills in what the admin left out from the shipped defaults, so new keys appear after an
     * upgrade. A missing or empty value takes the default; in a {@code typed} file a value written
     * as "" is kept, because that is how an admin turns a sound off, and a value that cannot be read
     * as the type of its default (a word where a number, true/false or a section belongs) gets the
     * default back with a warning, instead of stopping the whole load. Returns whether anything
     * was filled in or replaced.
     */
    private boolean merge(ConfigurationNode live, ConfigurationNode defaults, boolean typed) {
        if (live.virtual() || live.empty() && !(typed && "".equals(live.raw()))) {
            live.from(defaults);
            return true;
        }
        if (defaults.isMap()) {
            if (live.isMap()) {
                boolean changed = false;
                for (var entry : defaults.childrenMap().entrySet()) {
                    changed |= merge(live.node(entry.getKey()), entry.getValue(), typed);
                }
                return changed;
            }
            if (!typed) {
                return false;
            }
            this.log.warning("Ignoring '" + live.raw() + "' at " + live.path()
                    + ": a section belongs there. Using the default.");
            live.from(defaults);
            return true;
        }
        Object expected = defaults.raw();
        if (!typed || !(expected instanceof Boolean || expected instanceof Number) || readsAs(live, expected.getClass())) {
            return false;
        }
        this.log.warning("Ignoring '" + live.raw() + "' at " + live.path() + ": expected "
                + (expected instanceof Boolean ? "true or false" : "a number") + ". Using the default.");
        live.raw(expected);
        return true;
    }

    private static boolean readsAs(ConfigurationNode node, Class<?> type) {
        try {
            return node.get(type) != null;
        } catch (SerializationException ex) {
            return false;
        }
    }

    private void copyResource(String resourceName, Path target, boolean overwrite) throws IOException {
        if (!overwrite && Files.exists(target)) {
            return;
        }
        try (InputStream in = this.resources.getResourceAsStream(resourceName)) {
            if (in == null) {
                this.log.severe("Bundled resource missing: " + resourceName);
                return;
            }
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private YamlConfigurationLoader.Builder yamlLoader() {
        return YamlConfigurationLoader.builder()
                .defaultOptions(options -> options.serializers(builder -> builder
                        .register(Component.class, ComponentSerializer.MINI_MESSAGE)
                        .register(Boolean.class, StrictBoolean.SERIALIZER)
                        .register(Duration.class, new DurationSerializer(this.log))))
                .nodeStyle(NodeStyle.BLOCK);
    }

    /**
     * Reads durations written as {@code 3s}, {@code 24h}, {@code 1d12h}. An unreadable value
     * becomes {@code null} so the record's compact constructor substitutes its default, and the
     * mistake is logged instead of stopping the plugin.
     */
    private static final class DurationSerializer implements TypeSerializer<Duration> {

        private final Logger log;

        DurationSerializer(Logger log) {
            this.log = log;
        }

        @Override
        public @Nullable Duration deserialize(Type type, ConfigurationNode node) throws SerializationException {
            String text = node.getString();
            if (text == null) {
                return null;
            }
            if (ZERO_DURATION.matcher(text).matches()) {
                return Duration.ZERO;
            }
            try {
                return DurationParserUtil.parse(text);
            } catch (IllegalArgumentException ex) {
                this.log.warning("Ignoring invalid duration '" + text + "' at "
                        + node.path() + ": " + ex.getMessage() + ". Using the default.");
                return null;
            }
        }

        @Override
        public void serialize(Type type, @Nullable Duration obj, ConfigurationNode node) throws SerializationException {
            if (obj == null) {
                node.raw(null);
                return;
            }
            long seconds = obj.toSeconds();
            if (seconds != 0 && seconds % 3600 == 0) {
                node.set(seconds / 3600 + "h");
            } else if (seconds != 0 && seconds % 60 == 0) {
                node.set(seconds / 60 + "m");
            } else {
                node.set(seconds + "s");
            }
        }
    }
}
