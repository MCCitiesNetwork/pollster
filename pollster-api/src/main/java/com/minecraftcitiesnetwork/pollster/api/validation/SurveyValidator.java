package com.minecraftcitiesnetwork.pollster.api.validation;

import com.minecraftcitiesnetwork.pollster.api.condition.Condition;
import com.minecraftcitiesnetwork.pollster.api.condition.ConditionParseException;
import com.minecraftcitiesnetwork.pollster.api.condition.ConditionParser;
import com.minecraftcitiesnetwork.pollster.api.model.Option;
import com.minecraftcitiesnetwork.pollster.api.model.Question;
import com.minecraftcitiesnetwork.pollster.api.model.QuestionType;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyIds;
import com.minecraftcitiesnetwork.pollster.api.text.CodePoints;
import com.minecraftcitiesnetwork.pollster.api.validation.ValidationProblem.Code;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Structural rules plus the references and syntax of every {@code show-if} condition. */
public final class SurveyValidator {

    private static final int MIN_OPTIONS = 2;
    private static final int MAX_OPTIONS = 50;

    // Words the condition parser reserves, so a question key equal to one could never be referenced.
    private static final Set<String> CONDITION_KEYWORDS =
            Set.of("and", "or", "not", "in", "has", "answered", "answer", "permission");

    private SurveyValidator() {
    }

    public static List<ValidationProblem> validate(SurveyDefinition survey) {
        List<ValidationProblem> problems = new ArrayList<>();
        // Missing fields come first and stop the run: every later check would dereference them.
        checkRequiredFields(survey, problems);
        if (!problems.isEmpty()) {
            return problems;
        }
        if (!SurveyIds.isValidSlug(survey.id())) {
            problems.add(new ValidationProblem(null, Code.SURVEY_ID_INVALID, Map.of("id", String.valueOf(survey.id()))));
        }

        Set<String> seenQuestionKeys = new HashSet<>();
        List<Question> questions = survey.questions();
        for (int index = 0; index < questions.size(); index++) {
            Question question = questions.get(index);
            if (CONDITION_KEYWORDS.contains(question.key())) {
                problems.add(new ValidationProblem(question.key(), Code.QUESTION_KEY_RESERVED));
            }
            if (!SurveyIds.isValidKey(question.key())) {
                problems.add(new ValidationProblem(question.key(), Code.QUESTION_KEY_INVALID));
            }
            if (!seenQuestionKeys.add(question.key())) {
                problems.add(new ValidationProblem(question.key(), Code.QUESTION_KEY_DUPLICATE));
            }
            validateQuestion(question, problems);
            validateCondition(survey, index, problems);
        }
        return problems;
    }

    private static void checkRequiredFields(SurveyDefinition survey, List<ValidationProblem> problems) {
        if (survey.name() == null || CodePoints.isBlank(survey.name())) {
            problems.add(new ValidationProblem(null, Code.NAME_REQUIRED));
        }
        if (survey.rewards() == null) {
            problems.add(new ValidationProblem(null, Code.REWARDS_REQUIRED));
        }
        if (survey.questions() == null) {
            problems.add(new ValidationProblem(null, Code.QUESTIONS_REQUIRED));
            return;
        }
        for (Question question : survey.questions()) {
            String key = question.key();
            if (question.text() == null || CodePoints.isBlank(question.text())) {
                problems.add(new ValidationProblem(key, Code.QUESTION_TEXT_REQUIRED));
            }
            if (question.type() == null) {
                problems.add(new ValidationProblem(key, Code.QUESTION_TYPE_REQUIRED));
            } else if (question.options() == null) {
                problems.add(new ValidationProblem(key, Code.OPTIONS_REQUIRED));
            }
        }
    }

    private static void validateCondition(SurveyDefinition survey, int index, List<ValidationProblem> problems) {
        Question question = survey.questions().get(index);
        if (question.showIf() == null) {
            return;
        }
        Condition condition;
        try {
            condition = ConditionParser.parse(question.showIf());
        } catch (ConditionParseException e) {
            problems.add(new ValidationProblem(question.key(), Code.SHOW_IF_INVALID,
                    Map.of("reason", String.valueOf(e.getMessage()))));
            return;
        }
        for (Map.Entry<String, Set<String>> reference : condition.references().entrySet()) {
            String referencedKey = reference.getKey();
            int referencedIndex = survey.indexOf(referencedKey);
            if (referencedIndex < 0) {
                problems.add(new ValidationProblem(question.key(), Code.SHOW_IF_UNKNOWN_QUESTION,
                        Map.of("question", referencedKey)));
                continue;
            }
            if (referencedIndex >= index) {
                problems.add(new ValidationProblem(question.key(), Code.SHOW_IF_LATER_QUESTION,
                        Map.of("question", referencedKey)));
                continue;
            }
            Question referenced = survey.questions().get(referencedIndex);
            if (referenced.type() != QuestionType.TEXT) {
                Set<String> optionKeys = new HashSet<>();
                referenced.options().forEach(option -> optionKeys.add(option.key()));
                for (String value : reference.getValue()) {
                    if (!optionKeys.contains(value)) {
                        problems.add(new ValidationProblem(question.key(), Code.SHOW_IF_UNKNOWN_OPTION,
                                Map.of("question", referencedKey, "option", value)));
                    }
                }
            }
        }
        checkOperators(survey, condition, question, problems);
    }

    private static void checkOperators(
            SurveyDefinition survey, Condition condition, Question owner, List<ValidationProblem> problems) {
        switch (condition) {
            case Condition.And and -> {
                checkOperators(survey, and.l(), owner, problems);
                checkOperators(survey, and.r(), owner, problems);
            }
            case Condition.Or or -> {
                checkOperators(survey, or.l(), owner, problems);
                checkOperators(survey, or.r(), owner, problems);
            }
            case Condition.Not not -> checkOperators(survey, not.c(), owner, problems);
            case Condition.Has has -> survey.question(has.question())
                    .filter(target -> target.type() != QuestionType.MULTIPLE)
                    .ifPresent(target -> problems.add(new ValidationProblem(owner.key(), Code.SHOW_IF_HAS_NEEDS_MULTIPLE,
                            Map.of("question", target.key(), "column", String.valueOf(has.column())))));
            // A multiple-choice answer is a set, so ==, != and in are never true of it.
            case Condition.Equals equals -> onlyHasWorksOn(survey, equals.question(), "==", equals.column(), owner, problems);
            case Condition.NotEquals notEquals ->
                    onlyHasWorksOn(survey, notEquals.question(), "!=", notEquals.column(), owner, problems);
            case Condition.In in -> onlyHasWorksOn(survey, in.question(), "in", in.column(), owner, problems);
            default -> {
            }
        }
    }

    private static void onlyHasWorksOn(SurveyDefinition survey, String target, String operator, int column,
                                       Question owner, List<ValidationProblem> problems) {
        survey.question(target)
                .filter(question -> question.type() == QuestionType.MULTIPLE)
                .ifPresent(question -> problems.add(new ValidationProblem(owner.key(), Code.SHOW_IF_USE_HAS,
                        Map.of("operator", operator, "question", question.key(), "column", String.valueOf(column)))));
    }

    private static void validateQuestion(Question question, List<ValidationProblem> problems) {
        switch (question.type()) {
            case SINGLE -> validateOptions(question, problems);
            case MULTIPLE -> {
                validateOptions(question, problems);
                validateSelectionRange(question, problems);
            }
            case TEXT, YES_NO -> {
                // Nothing further: TEXT has no options and YES_NO's are fixed.
            }
        }
    }

    private static void validateOptions(Question question, List<ValidationProblem> problems) {
        int count = question.options().size();
        if (count < MIN_OPTIONS || count > MAX_OPTIONS) {
            problems.add(new ValidationProblem(question.key(), Code.OPTION_COUNT, Map.of("min", String.valueOf(MIN_OPTIONS),
                    "max", String.valueOf(MAX_OPTIONS), "count", String.valueOf(count))));
        }
        Set<String> seen = new HashSet<>();
        for (Option option : question.options()) {
            if (!SurveyIds.isValidKey(option.key())) {
                problems.add(new ValidationProblem(question.key(), Code.OPTION_KEY_INVALID,
                        Map.of("option", String.valueOf(option.key()))));
            }
            if (!seen.add(option.key())) {
                problems.add(new ValidationProblem(question.key(), Code.OPTION_KEY_DUPLICATE,
                        Map.of("option", String.valueOf(option.key()))));
            }
            if (option.label() == null || CodePoints.isBlank(option.label())) {
                problems.add(new ValidationProblem(question.key(), Code.OPTION_LABEL_REQUIRED,
                        Map.of("option", String.valueOf(option.key()))));
            }
        }
    }

    private static void validateSelectionRange(Question question, List<ValidationProblem> problems) {
        int max = question.effectiveMax();
        int count = question.options().size();
        if (question.min() < 0 || question.min() > max) {
            problems.add(new ValidationProblem(question.key(), Code.MIN_SELECTIONS_RANGE,
                    Map.of("min", String.valueOf(question.min()), "max", String.valueOf(max))));
        }
        if (max > count) {
            problems.add(new ValidationProblem(question.key(), Code.MAX_SELECTIONS_EXCEED_OPTIONS,
                    Map.of("max", String.valueOf(max), "count", String.valueOf(count))));
        }
        if (question.required() && question.min() == 0) {
            problems.add(new ValidationProblem(question.key(), Code.REQUIRED_NEEDS_MINIMUM));
        }
    }
}
