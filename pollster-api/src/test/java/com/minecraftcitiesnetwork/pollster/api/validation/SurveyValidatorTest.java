package com.minecraftcitiesnetwork.pollster.api.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.minecraftcitiesnetwork.pollster.api.model.Option;
import com.minecraftcitiesnetwork.pollster.api.model.Question;
import com.minecraftcitiesnetwork.pollster.api.model.QuestionType;
import com.minecraftcitiesnetwork.pollster.api.model.Reward;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyIds;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyStatus;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class SurveyValidatorTest {

    private static List<Option> options(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(i -> new Option("opt-" + i, "Option " + i)).toList();
    }

    private static Question single(String key, int optionCount) {
        return new Question(key, QuestionType.SINGLE, "Pick one", options(optionCount), true, 1, 0, null);
    }

    private static Question multiple(boolean required, int min, int max) {
        return multiple(4, required, min, max);
    }

    private static Question multiple(int optionCount, boolean required, int min, int max) {
        return new Question("many", QuestionType.MULTIPLE, "Pick some", options(optionCount), required, min, max,
                null);
    }

    private static SurveyDefinition survey(String id, Question... questions) {
        return new SurveyDefinition(id, "Name", "Description", SurveyStatus.DRAFT, false, false, false,
                List.of(), List.of(questions));
    }

    private static List<ValidationProblem> validate(Question... questions) {
        return SurveyValidator.validate(survey("town-vote", questions));
    }

    @Test
    void validate_acceptsMinimalSurvey() {
        assertTrue(validate(single("q1", 2)).isEmpty());
    }

    @Test
    void validate_rejectsBadSurveyId() {
        List<ValidationProblem> problems = SurveyValidator.validate(survey("A B", single("q1", 2)));
        assertEquals(1, problems.size());
        assertNull(problems.getFirst().questionKey());
        assertTrue(problems.getFirst().message().contains("id"));
    }

    @Test
    void validate_rejectsDuplicateQuestionKeys() {
        List<ValidationProblem> problems = validate(single("q1", 2), single("q1", 3));
        assertEquals(1, problems.size());
        assertEquals("q1", problems.getFirst().questionKey());
        assertTrue(problems.getFirst().message().contains("Duplicate question"));
    }

    @Test
    void validate_rejectsDuplicateOptionKeys() {
        Question q = new Question("q1", QuestionType.SINGLE, "Pick",
                List.of(new Option("a", "A"), new Option("a", "Another A")), true, 1, 0, null);
        List<ValidationProblem> problems = validate(q);
        assertEquals(1, problems.size());
        assertEquals("q1", problems.getFirst().questionKey());
        assertTrue(problems.getFirst().message().contains("Duplicate option"));
    }

    @Test
    void validate_rejectsChoiceWithOneOption() {
        assertEquals(1, validate(single("q1", 1)).size());
    }

    @Test
    void validate_rejectsChoiceWithFiftyOneOptions() {
        assertEquals(1, validate(single("q1", 51)).size());
    }

    @Test
    void validate_acceptsChoiceWithFiftyOptions() {
        assertTrue(validate(single("q1", 50)).isEmpty());
    }

    @Test
    void validate_rejectsMultipleMinAboveMax() {
        assertEquals(1, validate(multiple(true, 3, 2)).size());
    }

    @Test
    void validate_rejectsMultipleMaxAboveOptionCount() {
        assertEquals(1, validate(multiple(true, 1, 5)).size());
    }

    @Test
    void validate_rejectsMinZeroOnRequired() {
        assertEquals(1, validate(multiple(true, 0, 2)).size());
    }

    @Test
    void validate_acceptsMinZeroOnOptional() {
        assertTrue(validate(multiple(false, 0, 2)).isEmpty());
    }

    @Test
    void validate_acceptsMultipleMaxZeroAsOptionCount() {
        assertTrue(validate(multiple(true, 1, 0)).isEmpty());
    }

    @Test
    void question_yesNoAlwaysHasYesAndNoOptions() {
        Question q = new Question("q1", QuestionType.YES_NO, "Sure?", List.of(), true, 1, 0, null);
        assertEquals(List.of(new Option("yes", "Yes"), new Option("no", "No")), q.options());
    }

    @Test
    void survey_questionFindsByKey() {
        SurveyDefinition s = survey("town-vote", single("q1", 2));
        assertTrue(s.question("q1").isPresent());
        assertTrue(s.question("nope").isEmpty());
    }

    @Test
    void slugify_makesKeysFromLabels() {
        assertEquals("town-of-oakridge", SurveyIds.slugify("Town of Oakridge!"));
        assertEquals("option", SurveyIds.slugify("  "));
    }

    @Test
    void isValidSlug_enforcesLength() {
        assertTrue(SurveyIds.isValidSlug("abc"));
        assertFalse(SurveyIds.isValidSlug("ab"));
        assertFalse(SurveyIds.isValidSlug("a".repeat(49)));
    }

    private static Question withShowIf(Question q, String showIf) {
        return new Question(q.key(), q.type(), q.text(), q.options(), q.required(), q.min(), q.max(), showIf);
    }

    private static Question textQuestion(String key, String showIf) {
        return new Question(key, QuestionType.TEXT, "Why?", List.of(), false, 0, 0, showIf);
    }

    private static boolean anyMessageContains(List<ValidationProblem> problems, String... parts) {
        return problems.stream().anyMatch(p -> {
            for (String part : parts) {
                if (!p.message().contains(part)) {
                    return false;
                }
            }
            return true;
        });
    }

    @Test
    void validate_rejectsForwardReference() {
        List<ValidationProblem> problems = validate(withShowIf(single("q1", 2), "answer(q2) == \"opt-1\""),
                single("q2", 2));
        assertTrue(anyMessageContains(problems, "q2", "before"));
    }

    @Test
    void validate_rejectsSelfReference() {
        List<ValidationProblem> problems = validate(withShowIf(single("q1", 2), "answer(q1) == \"opt-1\""));
        assertTrue(anyMessageContains(problems, "q1", "before"));
    }

    @Test
    void validate_rejectsUnknownQuestionInCondition() {
        List<ValidationProblem> problems = validate(single("q1", 2), textQuestion("q2", "answer(ghost) answered"));
        assertTrue(anyMessageContains(problems, "ghost"));
    }

    @Test
    void validate_rejectsUnknownOptionInCondition() {
        List<ValidationProblem> problems = validate(single("party", 2),
                textQuestion("q2", "answer(party) == \"zzz\""));
        assertTrue(anyMessageContains(problems, "zzz"));
    }

    @Test
    void validate_acceptsAnyValueForTextQuestion() {
        assertTrue(validate(textQuestion("q1", null), textQuestion("q2", "answer(q1) == \"anything\"")).isEmpty());
    }

    @Test
    void validate_rejectsHasOnSingle() {
        List<ValidationProblem> problems = validate(single("party", 2),
                textQuestion("q2", "answer(party) has \"opt-1\""));
        assertTrue(anyMessageContains(problems, "has"));
    }

    @Test
    void validate_acceptsHasOnMultiple() {
        assertTrue(validate(multiple(false, 1, 0), textQuestion("q2", "answer(many) has \"opt-1\"")).isEmpty());
    }

    @Test
    void validate_reportsConditionSyntaxWithColumn() {
        List<ValidationProblem> problems = validate(single("q1", 2), textQuestion("q2", "answer(q1) == "));
        assertTrue(anyMessageContains(problems, "column"));
    }

    @Test
    void validate_rejectsKeywordQuestionKey() {
        for (String key : List.of("and", "or", "not", "in", "has", "answered", "answer", "permission")) {
            List<ValidationProblem> problems = validate(single(key, 2));
            assertTrue(problems.contains(new ValidationProblem(key, ValidationProblem.Code.QUESTION_KEY_RESERVED)),
                    problems.toString());
        }
    }

    private static SurveyDefinition raw(String name, List<Reward> rewards,
                                        List<Question> questions) {
        return new SurveyDefinition("town-vote", name, "d", SurveyStatus.DRAFT, false, false, false, rewards, questions);
    }

    private static void assertReports(List<ValidationProblem> problems, String fragment) {
        assertTrue(problems.stream().anyMatch(p -> p.message().contains(fragment)), problems.toString());
    }

    @Test
    void validate_reportsBlankSurveyName() {
        assertReports(SurveyValidator.validate(raw(" ", List.of(), List.of(single("q1", 2)))), "name");
        assertReports(SurveyValidator.validate(raw(null, List.of(), List.of(single("q1", 2)))), "name");
    }

    @Test
    void validate_reportsBlankQuestionText() {
        Question q = new Question("q1", QuestionType.SINGLE, " ", options(2), true, 1, 0, null);
        assertReports(SurveyValidator.validate(raw("N", List.of(), List.of(q))), "text");
    }

    @Test
    void validate_reportsNullQuestionType() {
        Question q = new Question("q1", null, "Pick", options(2), true, 1, 0, null);
        assertReports(SurveyValidator.validate(raw("N", List.of(), List.of(q))), "type");
    }

    @Test
    void validate_reportsNullOptions() {
        Question q = new Question("q1", QuestionType.SINGLE, "Pick", null, true, 1, 0, null);
        assertReports(SurveyValidator.validate(raw("N", List.of(), List.of(q))), "options");
    }

    @Test
    void validate_reportsNullRewardsAndQuestions() {
        assertReports(SurveyValidator.validate(raw("N", null, List.of(single("q1", 2)))), "rewards");
        assertReports(SurveyValidator.validate(raw("N", List.of(), null)), "questions");
    }

    @Test
    void validate_reportsAHugeConditionChainAsAProblemInsteadOfOverflowing() {
        String chain = String.join(" or ", Collections.nCopies(50_000, "permission(\"a\")"));
        Question gated = new Question("q2", QuestionType.SINGLE, "Pick one", options(2), true, 1, 0, chain);
        List<ValidationProblem> problems = validate(single("q1", 2), gated);
        assertTrue(problems.stream().anyMatch(p -> "q2".equals(p.questionKey())), problems.toString());
    }

    // --- ids and keys -----------------------------------------------------------------------------

    private static Question singleWithOptions(String key, Option... options) {
        return new Question(key, QuestionType.SINGLE, "Pick one", List.of(options), true, 1, 0, null);
    }

    private static Question yesNo(String key) {
        return new Question(key, QuestionType.YES_NO, "Sure?", List.of(), true, 1, 0, null);
    }

    @Test
    void validate_rejectsInvalidSurveyIds() {
        for (String id : List.of("", "ab", "a".repeat(49), "Town-Vote", "town_vote", "town vote", "town.vote")) {
            List<ValidationProblem> problems = SurveyValidator.validate(survey(id, single("q1", 2)));
            assertEquals(1, problems.size(), id);
            assertNull(problems.getFirst().questionKey(), id);
        }
    }

    @Test
    void validate_acceptsSurveyIdAtTheLengthLimit() {
        assertTrue(SurveyValidator.validate(survey("a".repeat(48), single("q1", 2))).isEmpty());
    }

    @Test
    void validate_rejectsInvalidQuestionKeys() {
        for (String key : List.of("", "Q1", "q 1", "q_1", "q.1", "a".repeat(49))) {
            List<ValidationProblem> problems = validate(single(key, 2));
            assertEquals(1, problems.size(), key);
            assertEquals(key, problems.getFirst().questionKey(), key);
        }
    }

    @Test
    void validate_acceptsQuestionKeyAtTheLengthLimit() {
        assertTrue(validate(single("a".repeat(48), 2)).isEmpty());
    }

    @Test
    void validate_rejectsInvalidOptionKeys() {
        for (String key : List.of("", "A", "a b", "a_b", "a".repeat(49))) {
            List<ValidationProblem> problems = validate(singleWithOptions("q1", new Option(key, "X"),
                    new Option("ok", "Ok")));
            assertEquals(1, problems.size(), key);
            assertEquals("q1", problems.getFirst().questionKey(), key);
        }
    }

    @Test
    void validate_reportsEachExtraDuplicateQuestionKey() {
        List<ValidationProblem> problems = validate(single("q1", 2), single("q1", 2), single("q1", 2));
        assertEquals(2, problems.size());
    }

    @Test
    void validate_reportsDuplicateQuestionKeysThatAreNotAdjacent() {
        List<ValidationProblem> problems = validate(single("q1", 2), single("q2", 2), single("q1", 2));
        assertEquals(1, problems.size());
        assertEquals("q1", problems.getFirst().questionKey());
    }

    @Test
    void validate_reportsDuplicateOptionKeysThatAreNotAdjacent() {
        List<ValidationProblem> problems = validate(singleWithOptions("q1",
                new Option("a", "A"), new Option("b", "B"), new Option("a", "A again")));
        assertEquals(1, problems.size());
        assertEquals("q1", problems.getFirst().questionKey());
    }

    @Test
    void validate_rejectsDuplicateOptionKeysOnMultiple() {
        Question q = new Question("many", QuestionType.MULTIPLE, "Pick",
                List.of(new Option("a", "A"), new Option("a", "B"), new Option("c", "C")), false, 0, 0, null);
        List<ValidationProblem> problems = validate(q);
        assertEquals(1, problems.size());
        assertEquals("many", problems.getFirst().questionKey());
    }

    @Test
    void validate_allowsTheSameOptionKeyInDifferentQuestions() {
        assertTrue(validate(single("q1", 2), single("q2", 2)).isEmpty());
    }

    // --- option counts ------------------------------------------------------------------------------

    @Test
    void validate_rejectsSingleWithNoOptions() {
        List<ValidationProblem> problems = validate(single("q1", 0));
        assertEquals(1, problems.size());
        assertEquals("q1", problems.getFirst().questionKey());
    }

    @Test
    void validate_rejectsMultipleWithNoOptions() {
        List<ValidationProblem> problems = validate(multiple(0, false, 0, 0));
        assertEquals(1, problems.size());
        assertEquals("many", problems.getFirst().questionKey());
    }

    @Test
    void validate_rejectsMultipleWithOneOption() {
        assertEquals(1, validate(multiple(1, false, 0, 0)).size());
    }

    @Test
    void validate_acceptsTextWithoutOptions() {
        assertTrue(validate(textQuestion("q1", null)).isEmpty());
    }

    @Test
    void validate_acceptsYesNo() {
        assertTrue(validate(yesNo("q1")).isEmpty());
    }

    // --- MULTIPLE selection range -------------------------------------------------------------------

    @Test
    void validate_rejectsNegativeMin() {
        List<ValidationProblem> problems = validate(multiple(false, -1, 2));
        assertEquals(1, problems.size());
        assertEquals("many", problems.getFirst().questionKey());
    }

    @Test
    void validate_rejectsNegativeMax() {
        List<ValidationProblem> problems = validate(multiple(false, 0, -1));
        assertEquals(1, problems.size());
        assertEquals("many", problems.getFirst().questionKey());
    }

    @Test
    void validate_rejectsMinAboveOptionCountWhenMaxDefaults() {
        assertEquals(1, validate(multiple(true, 5, 0)).size());
    }

    @Test
    void validate_acceptsMinEqualToMax() {
        assertTrue(validate(multiple(true, 2, 2)).isEmpty());
    }

    @Test
    void validate_acceptsMaxEqualToOptionCount() {
        assertTrue(validate(multiple(true, 1, 4)).isEmpty());
        assertTrue(validate(multiple(true, 4, 4)).isEmpty());
    }

    @Test
    void validate_reportsMinAboveMaxAndMaxAboveCountTogether() {
        assertEquals(2, validate(multiple(true, 6, 5)).size());
    }

    @Test
    void validate_ignoresMinAndMaxOnSingle() {
        Question q = new Question("q1", QuestionType.SINGLE, "Pick", options(2), true, 9, 7, null);
        assertTrue(validate(q).isEmpty());
    }

    // --- show-if references ---------------------------------------------------------------------

    private static List<ValidationProblem> problemsFor(List<ValidationProblem> problems, String key) {
        return problems.stream().filter(p -> key.equals(p.questionKey())).toList();
    }

    @Test
    void validate_attributesConditionProblemsToTheGatedQuestion() {
        List<ValidationProblem> problems = validate(single("q1", 2), textQuestion("q2", "answer(ghost) answered"));
        assertEquals(1, problems.size());
        assertEquals("q2", problems.getFirst().questionKey());
    }

    @Test
    void validate_rejectsReferenceToALaterQuestionEvenWithAValidOption() {
        List<ValidationProblem> problems = validate(textQuestion("q1", "answer(q2) == \"opt-1\""), single("q2", 2));
        assertEquals(1, problems.size());
        assertEquals("q1", problems.getFirst().questionKey());
    }

    @Test
    void validate_rejectsUnknownOptionInEveryComparison() {
        for (String showIf : List.of("answer(party) != \"zzz\"", "answer(party) in [\"opt-1\", \"zzz\"]",
                "not answer(party) == \"zzz\"", "permission(\"p\") or answer(party) == \"zzz\"")) {
            List<ValidationProblem> problems = validate(single("party", 2), textQuestion("q2", showIf));
            assertEquals(1, problems.size(), showIf);
            assertEquals("q2", problems.getFirst().questionKey(), showIf);
        }
    }

    @Test
    void validate_reportsEachUnknownOptionInAList() {
        List<ValidationProblem> problems = validate(single("party", 2),
                textQuestion("q2", "answer(party) in [\"x\", \"y\"]"));
        assertEquals(2, problems.size());
    }

    @Test
    void validate_comparesOptionKeysCaseSensitively() {
        assertEquals(1, validate(single("party", 2), textQuestion("q2", "answer(party) == \"OPT-1\"")).size());
    }

    @Test
    void validate_rejectsUnknownOptionInHasOnMultiple() {
        List<ValidationProblem> problems = validate(multiple(false, 0, 0),
                textQuestion("q2", "answer(many) has \"zzz\""));
        assertEquals(1, problems.size());
        assertEquals("q2", problems.getFirst().questionKey());
    }

    @Test
    void validate_checksYesNoConditionsAgainstYesAndNo() {
        assertTrue(validate(yesNo("agree"), textQuestion("q2", "answer(agree) == \"yes\"")).isEmpty());
        assertTrue(validate(yesNo("agree"), textQuestion("q2", "answer(agree) != \"no\"")).isEmpty());
        assertEquals(1, validate(yesNo("agree"), textQuestion("q2", "answer(agree) == \"Yes\"")).size());
        assertEquals(1, validate(yesNo("agree"), textQuestion("q2", "answer(agree) == \"maybe\"")).size());
    }

    @Test
    void validate_rejectsHasOnTextAndYesNo() {
        assertEquals(1, problemsFor(validate(textQuestion("t", null),
                textQuestion("q2", "answer(t) has \"x\"")), "q2").size());
        assertEquals(1, problemsFor(validate(yesNo("agree"),
                textQuestion("q2", "answer(agree) has \"yes\"")), "q2").size());
    }

    @Test
    void validate_rejectsEqualsAndInOnAMultipleQuestion_whichCouldNeverBeTrue() {
        for (String showIf : List.of("answer(many) == \"opt-1\"", "answer(many) != \"opt-1\"",
                "answer(many) in [\"opt-1\", \"opt-2\"]", "not (answer(many) == \"opt-1\")")) {
            List<ValidationProblem> problems = problemsFor(validate(multiple(true, 1, 0),
                    textQuestion("q2", showIf)), "q2");
            assertEquals(1, problems.size(), showIf);
            assertTrue(problems.getFirst().message().contains("has"), problems.getFirst().message());
        }
    }

    @Test
    void validate_acceptsHasOnAMultipleQuestion() {
        assertTrue(problemsFor(validate(multiple(true, 1, 0),
                textQuestion("q2", "answer(many) has \"opt-1\"")), "q2").isEmpty());
    }

    @Test
    void validate_findsHasMisuseInsideNestedConditions() {
        List<ValidationProblem> problems = validate(single("party", 2),
                textQuestion("q2", "permission(\"p\") or not (answer(party) has \"opt-1\")"));
        assertEquals(1, problems.size());
        assertEquals("q2", problems.getFirst().questionKey());
    }

    @Test
    void validate_acceptsPermissionOnlyCondition() {
        assertTrue(validate(textQuestion("q1", "permission(\"pollster.vip\")")).isEmpty());
    }

    @Test
    void validate_acceptsAnsweredOnAnEarlierQuestion() {
        assertTrue(validate(single("q1", 2), textQuestion("q2", "answer(q1) answered")).isEmpty());
    }

    @Test
    void validate_reportsUnknownAndForwardReferencesInOneCondition() {
        List<ValidationProblem> problems = validate(single("q1", 2),
                textQuestion("q2", "answer(ghost) answered or answer(q3) answered"), single("q3", 2));
        assertEquals(2, problemsFor(problems, "q2").size());
        assertEquals(2, problems.size());
    }

    @Test
    void validate_reportsASyntaxErrorOncePerQuestion() {
        List<ValidationProblem> problems = validate(textQuestion("q1", "answer(q0) == \"a"));
        assertEquals(1, problems.size());
        assertEquals("q1", problems.getFirst().questionKey());
    }

    @Test
    void validate_rejectsEmptyShowIf() {
        assertEquals(1, validate(textQuestion("q1", "")).size());
    }

    // --- accumulation and early exit ---------------------------------------------------------------

    @Test
    void validate_collectsProblemsFromEveryQuestion() {
        List<ValidationProblem> problems = SurveyValidator.validate(survey("A B",
                single("Bad", 2), single("q2", 1), multiple(true, 3, 2)));
        assertNull(problems.get(0).questionKey());
        assertEquals(List.of("Bad", "q2", "many"), problems.stream().skip(1).map(ValidationProblem::questionKey).toList());
    }

    @Test
    void validate_stopsAfterMissingFieldsWithoutCheckingTheRest() {
        Question nullOptions = new Question("Bad Key", QuestionType.SINGLE, "Pick", null, true, 1, 0, "answer(");
        List<ValidationProblem> problems = SurveyValidator.validate(
                new SurveyDefinition("A B", "N", "d", SurveyStatus.DRAFT, false, false, false, List.of(),
                        List.of(nullOptions)));
        assertEquals(1, problems.size());
        assertEquals("Bad Key", problems.getFirst().questionKey());
    }

    @Test
    void aNameOrQuestionTextOfOnlyInvisibleCharactersIsRefused() {
        // String.isBlank() misses no-break and zero-width spaces: such a name shows nothing.
        Question q = new Question("q", QuestionType.TEXT, "\u200B\u00A0", List.of(), true, 0, 0, null);
        SurveyDefinition s = new SurveyDefinition("poll-one", "\u3000\u200D", "", SurveyStatus.DRAFT, false, false,
                false, List.of(), List.of(q));

        List<String> messages = SurveyValidator.validate(s).stream().map(ValidationProblem::message).toList();

        assertTrue(messages.contains("Survey name is required."), messages.toString());
        assertTrue(messages.contains("Question text is required."), messages.toString());
    }

    @Test
    void anOptionLabelThatIsMissingOrOnlyInvisibleCharactersIsRefused() {
        // Players would see an option with nothing on it.
        for (String label : new String[] {null, "", " ", "\u200B\u00A0"}) {
            Question q = new Question("q1", QuestionType.SINGLE, "Pick",
                    List.of(new Option("a", label), new Option("b", "B")), true, 1, 0, null);

            List<String> messages = SurveyValidator.validate(raw("N", List.of(), List.of(q))).stream()
                    .map(ValidationProblem::message).toList();

            assertTrue(messages.contains("Option \"a\" needs a label."), label + " -> " + messages);
        }
    }
}
