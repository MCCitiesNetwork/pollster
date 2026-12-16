package com.minecraftcitiesnetwork.pollster.api.validation;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * One thing wrong with a survey. The {@link Code} says what, and {@code values} fill in its
 * message, so a plugin can show the problem in its own words; {@link #message()} is the English.
 *
 * @param questionKey the question the problem belongs to, or null for a survey-level problem
 * @param values      the named values the code's message uses, such as an option key
 */
public record ValidationProblem(@Nullable String questionKey, Code code, Map<String, String> values) {

    private static final Pattern PLACEHOLDER = Pattern.compile("<([a-z]+)>");

    /** Every kind of problem, with its English message; {@code <name>} marks a value. */
    public enum Code {
        SURVEY_ID_INVALID("Survey id must be 3 to 48 characters of a-z, 0-9 and '-': \"<id>\"."),
        /** Raised by the server, which knows the ids in use; the validator never sees other surveys. */
        SURVEY_ID_TAKEN("A survey with id \"<id>\" already exists."),
        NAME_REQUIRED("Survey name is required."),
        REWARDS_REQUIRED("Survey rewards list is required (it may be empty)."),
        QUESTIONS_REQUIRED("Survey questions list is required."),
        NO_QUESTIONS("A survey needs at least one question to open."),
        QUESTION_KEY_RESERVED("This key is a condition keyword; pick another."),
        QUESTION_KEY_INVALID("Question key must be 1 to 48 characters of a-z, 0-9 and '-'."),
        QUESTION_KEY_DUPLICATE("Duplicate question key."),
        QUESTION_TEXT_REQUIRED("Question text is required."),
        QUESTION_TYPE_REQUIRED("Question type is required."),
        OPTIONS_REQUIRED("Question options list is required."),
        OPTION_COUNT("A choice question needs <min> to <max> options, found <count>."),
        OPTION_KEY_INVALID("Option key must be 1 to 48 characters of a-z, 0-9 and '-': \"<option>\"."),
        OPTION_KEY_DUPLICATE("Duplicate option key \"<option>\"."),
        OPTION_LABEL_REQUIRED("Option \"<option>\" needs a label."),
        MIN_SELECTIONS_RANGE("Minimum selections (<min>) must be between 0 and the maximum (<max>)."),
        MAX_SELECTIONS_EXCEED_OPTIONS("Maximum selections (<max>) cannot exceed the option count (<count>)."),
        REQUIRED_NEEDS_MINIMUM("A required question needs a minimum of at least 1; allow 0 only on optional questions."),
        SHOW_IF_INVALID("Invalid show-if: <reason>"),
        SHOW_IF_UNKNOWN_QUESTION("show-if refers to unknown question \"<question>\"."),
        SHOW_IF_LATER_QUESTION("show-if refers to \"<question>\", which must come before this question."),
        SHOW_IF_UNKNOWN_OPTION("show-if compares \"<question>\" with \"<option>\", which is not one of its options."),
        SHOW_IF_HAS_NEEDS_MULTIPLE("show-if uses has on \"<question>\" (column <column>); has only works on "
                + "multiple-choice questions."),
        SHOW_IF_USE_HAS("show-if uses <operator> on \"<question>\" (column <column>), which is never true of a "
                + "multiple-choice answer; use has instead.");

        private final String english;
        private final Set<String> placeholders;

        Code(String english) {
            this.english = english;
            this.placeholders = PLACEHOLDER.matcher(english).results().map(m -> m.group(1))
                    .collect(Collectors.toUnmodifiableSet());
        }

        /** The English message, with {@code <name>} where each value goes. */
        public String english() {
            return this.english;
        }

        /** The names of the values this code's message uses. */
        public Set<String> placeholders() {
            return this.placeholders;
        }

        /** The code in lower case with dashes, such as {@code option-key-duplicate}, for message keys. */
        public String key() {
            return name().toLowerCase(Locale.ROOT).replace('_', '-');
        }
    }

    public ValidationProblem {
        values = Map.copyOf(values);
        if (!values.keySet().equals(code.placeholders())) {
            throw new IllegalArgumentException(code + " needs the values " + code.placeholders()
                    + ", not " + values.keySet() + ".");
        }
    }

    /** A problem whose message uses no values. */
    public ValidationProblem(@Nullable String questionKey, Code code) {
        this(questionKey, code, Map.of());
    }

    /** The English message with this problem's values filled in, each exactly as written. */
    public String message() {
        return PLACEHOLDER.matcher(this.code.english())
                .replaceAll(m -> Matcher.quoteReplacement(this.values.get(m.group(1))));
    }

    /** The problem as one English line, naming its question when it has one. */
    public String describe() {
        return this.questionKey == null ? message() : "Question \"" + this.questionKey + "\": " + message();
    }

    /**
     * Several problems as one English line, for logs and exception messages. A message may itself
     * contain "; ", so code that shows problems separately keeps the list, never this text.
     */
    public static String describe(List<ValidationProblem> problems) {
        return problems.stream().map(ValidationProblem::describe).collect(Collectors.joining("; "));
    }
}
