package com.minecraftcitiesnetwork.pollster.store;

import com.minecraftcitiesnetwork.pollster.api.model.Option;
import com.minecraftcitiesnetwork.pollster.api.model.Question;
import com.minecraftcitiesnetwork.pollster.api.model.QuestionType;
import com.minecraftcitiesnetwork.pollster.api.model.Reward;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyStatus;
import com.minecraftcitiesnetwork.pollster.config.StrictBoolean;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;

/**
 * Converts between {@link SurveyDefinition} and its YAML node tree.
 *
 * <p>Reading is strict: survey files are edited by hand, and a misspelt key ({@code anonymus}) or an
 * unreadable value ({@code anonymous: tru}) would otherwise be dropped or read as a default without a
 * word, quietly changing the survey. Either refuses the file, with a reason that names the problem.
 */
public final class SurveyFileCodec {

    /** The reward type names, as survey files spell them and the rewards editor offers them. */
    public static final String REWARD_COMMAND = "command";
    public static final String REWARD_PLAYER_COMMAND = "player-command";
    public static final String REWARD_MESSAGE = "message";
    public static final String REWARD_TITLE = "title";
    public static final String REWARD_BROADCAST = "broadcast";

    /** The name a reward is stored under. */
    public static String rewardType(Reward reward) {
        return switch (reward) {
            case Reward.CommandReward r -> REWARD_COMMAND;
            case Reward.PlayerCommandReward r -> REWARD_PLAYER_COMMAND;
            case Reward.MessageReward r -> REWARD_MESSAGE;
            case Reward.TitleReward r -> REWARD_TITLE;
            case Reward.BroadcastReward r -> REWARD_BROADCAST;
        };
    }

    public SurveyDefinition read(String id, ConfigurationNode root) throws SerializationException {
        Fields fields = Fields.of(root, "The file must contain a map of survey settings.");
        String name = string(fields.get("name"), id);
        String description = string(fields.get("description"), "");
        SurveyStatus status = readStatus(fields.get("status"));
        boolean anonymous = bool(fields.get("anonymous"), false);
        boolean featured = bool(fields.get("featured"), false);
        boolean requiresPermission = bool(fields.get("requires-permission"), false);
        ConfigurationNode rewardNodes = fields.get("rewards");
        ConfigurationNode questionNodes = fields.get("questions");
        fields.rejectUnread("The survey");

        List<Reward> rewards = new ArrayList<>();
        for (ConfigurationNode node : list(rewardNodes)) {
            rewards.add(readReward(node));
        }
        List<Question> questions = new ArrayList<>();
        for (ConfigurationNode node : list(questionNodes)) {
            questions.add(readQuestion(node));
        }
        return new SurveyDefinition(id, name, description, status, anonymous, featured, requiresPermission,
                rewards, questions);
    }

    public void write(SurveyDefinition s, ConfigurationNode root) throws SerializationException {
        root.node("name").set(s.name());
        root.node("description").set(s.description());
        root.node("status").set(s.status().name());
        root.node("anonymous").set(s.anonymous());
        root.node("featured").set(s.featured());
        root.node("requires-permission").set(s.requiresPermission());
        ConfigurationNode rewards = root.node("rewards");
        rewards.raw(null);
        rewards.set(List.of());
        for (Reward reward : s.rewards()) {
            writeReward(reward, rewards.appendListNode());
        }
        ConfigurationNode questions = root.node("questions");
        questions.raw(null);
        questions.set(List.of());
        for (Question question : s.questions()) {
            writeQuestion(question, questions.appendListNode());
        }
    }

    private static SurveyStatus readStatus(ConfigurationNode node) throws SerializationException {
        String raw = string(node, null);
        return raw == null ? SurveyStatus.DRAFT : enumValue(SurveyStatus.class, raw, "Unknown status");
    }

    /** {@code raw} as one of {@code type}'s constants, any case; {@code unknown} starts the error naming them. */
    private static <E extends Enum<E>> E enumValue(Class<E> type, String raw, String unknown) throws SerializationException {
        try {
            return Enum.valueOf(type, raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new SerializationException(unknown + " \"" + raw + "\" (expected one of "
                    + List.of(type.getEnumConstants()) + ").");
        }
    }

    private static Question readQuestion(ConfigurationNode node) throws SerializationException {
        Fields fields = Fields.of(node, "Each question must be a section with a key, type and text.");
        String key = string(fields.get("key"), null);
        if (key == null) {
            throw new SerializationException("A question is missing its key.");
        }
        String rawType = string(fields.get("type"), null);
        String text = string(fields.get("text"), "");
        boolean required = bool(fields.get("required"), true);
        String showIf = string(fields.get("show-if"), null);
        ConfigurationNode optionNodes = fields.get("options");
        ConfigurationNode min = fields.get("min");
        ConfigurationNode max = fields.get("max");
        fields.rejectUnread("Question \"" + key + "\"");
        if (rawType == null) {
            throw new SerializationException("Question \"" + key + "\" is missing its type.");
        }
        QuestionType type = enumValue(QuestionType.class, rawType, "Question \"" + key + "\" has unknown type");
        boolean multiple = type == QuestionType.MULTIPLE;
        if (!type.takesOptions() && !absent(optionNodes)) {
            throw new SerializationException("Question \"" + key + "\" is " + type
                    + ", which has no options to list; only SINGLE and MULTIPLE questions take options.");
        }
        if (!multiple && (!absent(min) || !absent(max))) {
            throw new SerializationException("Question \"" + key + "\" is " + type
                    + ": min and max only apply to MULTIPLE questions.");
        }
        List<Option> options = new ArrayList<>();
        for (ConfigurationNode optionNode : list(optionNodes)) {
            Fields option = Fields.of(optionNode, "Question \"" + key + "\" has an option that is not a section.");
            String optionKey = string(option.get("key"), null);
            if (optionKey == null) {
                throw new SerializationException("Question \"" + key + "\" has an option without a key.");
            }
            String label = string(option.get("label"), optionKey);
            option.rejectUnread("Option \"" + optionKey + "\" of question \"" + key + "\"");
            options.add(new Option(optionKey, label));
        }
        return new Question(key, type, text, options, required,
                multiple ? integer(min, 1) : 0,
                multiple ? integer(max, 0) : 0,
                showIf);
    }

    private static void writeQuestion(Question q, ConfigurationNode node) throws SerializationException {
        node.node("key").set(q.key());
        node.node("type").set(q.type().name());
        node.node("text").set(q.text());
        if (!q.required()) {
            node.node("required").set(false);
        }
        if (q.type() == QuestionType.MULTIPLE) {
            node.node("min").set(q.min());
            if (q.max() != 0) {
                node.node("max").set(q.max());
            }
        }
        if (q.showIf() != null) {
            node.node("show-if").set(q.showIf());
        }
        if (q.type().takesOptions()) {
            ConfigurationNode options = node.node("options");
            for (Option option : q.options()) {
                ConfigurationNode entry = options.appendListNode();
                entry.node("key").set(option.key());
                entry.node("label").set(option.label());
            }
        }
    }

    private static Reward readReward(ConfigurationNode node) throws SerializationException {
        var entries = node.childrenMap();
        if (entries.size() != 1) {
            throw new SerializationException("A reward must have exactly one key, found " + entries.keySet() + ".");
        }
        String kind = String.valueOf(entries.keySet().iterator().next());
        ConfigurationNode value = entries.values().iterator().next();
        return switch (kind) {
            case REWARD_COMMAND -> new Reward.CommandReward(requireString(kind, value));
            case REWARD_PLAYER_COMMAND -> new Reward.PlayerCommandReward(requireString(kind, value));
            case REWARD_MESSAGE -> new Reward.MessageReward(requireString(kind, value));
            case REWARD_BROADCAST -> new Reward.BroadcastReward(requireString(kind, value));
            case REWARD_TITLE -> {
                Fields fields = Fields.of(value, "Reward \"title\" needs a section with title and subtitle.");
                String title = string(fields.get("title"), "");
                String subtitle = string(fields.get("subtitle"), "");
                fields.rejectUnread("Reward \"title\"");
                yield new Reward.TitleReward(title, subtitle);
            }
            default -> throw new SerializationException("Unknown reward type \"" + kind + "\".");
        };
    }

    private static String requireString(String kind, ConfigurationNode value) throws SerializationException {
        String text = string(value, null);
        if (text == null) {
            throw new SerializationException("Reward \"" + kind + "\" needs a text value.");
        }
        return text;
    }

    // ---- strict readers ---------------------------------------------------------------------

    /**
     * A section's keys, read one at a time. The keys read are the ones this codec knows, so any
     * other key in the file is a typo or a setting from somewhere else, and is refused.
     */
    private static final class Fields {

        private final ConfigurationNode node;
        private final Set<String> read = new TreeSet<>();

        private Fields(ConfigurationNode node) {
            this.node = node;
        }

        /** The fields of a section; {@code notSection} is the refusal when the node is anything else. */
        static Fields of(ConfigurationNode node, String notSection) throws SerializationException {
            if (!node.isMap()) {
                throw new SerializationException(notSection);
            }
            return new Fields(node);
        }

        ConfigurationNode get(String key) {
            this.read.add(key);
            return this.node.node(key);
        }

        void rejectUnread(String what) throws SerializationException {
            for (Object key : this.node.childrenMap().keySet()) {
                if (!this.read.contains(String.valueOf(key))) {
                    throw new SerializationException(what + " has an unknown key \"" + key + "\" (known keys: "
                            + this.read + ").");
                }
            }
        }
    }

    /** Not written, or written with no value ({@code key:}). */
    private static boolean absent(ConfigurationNode node) {
        return node.virtual() || node.raw() == null;
    }

    private static List<? extends ConfigurationNode> list(ConfigurationNode node) throws SerializationException {
        if (absent(node)) {
            return List.of();
        }
        if (!node.isList()) {
            throw new SerializationException("\"" + node.key() + "\" must be a list.");
        }
        return node.childrenList();
    }

    private static String string(ConfigurationNode node, String fallback) throws SerializationException {
        if (absent(node)) {
            return fallback;
        }
        if (node.isMap() || node.isList()) {
            throw new SerializationException("\"" + node.key() + "\" must be text, not a section or list.");
        }
        return node.getString();
    }

    private static boolean bool(ConfigurationNode node, boolean fallback) throws SerializationException {
        if (absent(node)) {
            return fallback;
        }
        Boolean value = StrictBoolean.read(node);
        if (value == null) {
            throw new SerializationException("\"" + node.key() + "\" must be true or false, not \"" + node.raw() + "\".");
        }
        return value;
    }

    private static int integer(ConfigurationNode node, int fallback) throws SerializationException {
        if (absent(node)) {
            return fallback;
        }
        if (!node.isMap() && !node.isList()) {
            try {
                Integer value = node.get(Integer.class);
                if (value != null) {
                    return value;
                }
            } catch (SerializationException e) {
                // Refused below, with the value in the message.
            }
        }
        throw new SerializationException("\"" + node.key() + "\" must be a whole number, not \""
                + node.raw() + "\".");
    }

    private static void writeReward(Reward reward, ConfigurationNode node) throws SerializationException {
        ConfigurationNode value = node.node(rewardType(reward));
        switch (reward) {
            case Reward.CommandReward r -> value.set(r.command());
            case Reward.PlayerCommandReward r -> value.set(r.command());
            case Reward.MessageReward r -> value.set(r.miniMessage());
            case Reward.BroadcastReward r -> value.set(r.miniMessage());
            case Reward.TitleReward r -> {
                value.node("title").set(r.title());
                value.node("subtitle").set(r.subtitle());
            }
        }
    }
}
