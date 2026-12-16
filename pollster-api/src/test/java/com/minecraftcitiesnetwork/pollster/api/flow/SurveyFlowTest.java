package com.minecraftcitiesnetwork.pollster.api.flow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.minecraftcitiesnetwork.pollster.api.model.Option;
import com.minecraftcitiesnetwork.pollster.api.model.Question;
import com.minecraftcitiesnetwork.pollster.api.model.QuestionType;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyStatus;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

class SurveyFlowTest {

    private static final List<Option> AB = List.of(new Option("a", "A"), new Option("b", "B"), new Option("c", "C"));

    private static Question single(String key, String showIf) {
        return new Question(key, QuestionType.SINGLE, "Pick", AB, true, 1, 0, showIf);
    }

    private static Question text(String key, boolean required) {
        return new Question(key, QuestionType.TEXT, "Say", List.of(), required, 0, 0, null);
    }

    private static Question multiple(String key, int min, int max) {
        return new Question(key, QuestionType.MULTIPLE, "Pick some", AB, true, min, max, null);
    }

    private static SurveyFlow flow(Predicate<String> permissions, Question... questions) {
        SurveyDefinition survey = new SurveyDefinition("test-survey", "Name", "Desc", SurveyStatus.OPEN, false, false,
                false, List.of(), List.of(questions));
        return new SurveyFlow(survey, permissions, Instant.EPOCH);
    }

    private static SurveyFlow flow(Question... questions) {
        return flow(node -> false, questions);
    }

    private static Answer.Choice choice(String key) {
        return new Answer.Choice(key);
    }

    private static String currentKey(SurveyFlow flow) {
        return flow.current().orElseThrow().key();
    }

    @Test
    void forward_skipsHiddenQuestions() {
        SurveyFlow flow = flow(single("q1", null), single("q2", "answer(q1) == \"a\""), single("q3", null));
        assertTrue(flow.answer(choice("b")) instanceof AnswerResult.Accepted);
        assertEquals("q3", currentKey(flow));
        assertEquals(2, flow.visibleCount());
    }

    @Test
    void back_thenChangingAnswer_dropsNowHiddenAnswers() {
        SurveyFlow flow = flow(single("q1", null), single("q2", "answer(q1) == \"a\""), single("q3", null));
        flow.answer(choice("a"));
        flow.answer(choice("c"));
        assertTrue(flow.back());
        assertTrue(flow.back());
        flow.answer(choice("b"));
        assertFalse(flow.answers().containsKey("q2"));
        assertEquals("q3", currentKey(flow));
    }

    @Test
    void back_keepsStillVisibleAnswers() {
        SurveyFlow flow = flow(single("q1", null), single("q2", null));
        flow.answer(choice("a"));
        flow.answer(choice("b"));
        flow.back();
        assertEquals(choice("b"), flow.answerFor("q2").orElseThrow());
        flow.back();
        flow.answer(choice("c"));
        assertEquals(choice("b"), flow.answerFor("q2").orElseThrow());
    }

    @Test
    void back_atFirstQuestion_returnsFalse() {
        SurveyFlow flow = flow(single("q1", null));
        assertFalse(flow.back());
    }

    @Test
    void answer_rejectsEmptyRequiredText() {
        SurveyFlow flow = flow(text("q1", true));
        assertEquals(new AnswerResult.Invalid(AnswerResult.Reason.REQUIRED), flow.answer(new Answer.Text("  ")));
    }

    @Test
    void answer_rejectsTooLongText() {
        SurveyFlow flow = flow(text("q1", true));
        assertEquals(new AnswerResult.Invalid(AnswerResult.Reason.TOO_LONG),
                flow.answer(new Answer.Text("x".repeat(256))));
        assertTrue(flow.answer(new Answer.Text("x".repeat(255))) instanceof AnswerResult.Accepted);
    }

    @Test
    void answer_rejectsUnknownOption() {
        SurveyFlow flow = flow(single("q1", null));
        assertEquals(new AnswerResult.Invalid(AnswerResult.Reason.NOT_AN_OPTION), flow.answer(choice("zzz")));
    }

    @Test
    void answer_rejectsWrongType() {
        SurveyFlow flow = flow(single("q1", null));
        assertEquals(new AnswerResult.Invalid(AnswerResult.Reason.WRONG_TYPE), flow.answer(new Answer.Text("a")));
    }

    @Test
    void answer_enforcesMinMax() {
        SurveyFlow flow = flow(multiple("q1", 2, 2));
        assertEquals(new AnswerResult.Invalid(AnswerResult.Reason.TOO_FEW),
                flow.answer(new Answer.Choices(Set.of("a"))));
        assertEquals(new AnswerResult.Invalid(AnswerResult.Reason.TOO_MANY),
                flow.answer(new Answer.Choices(new LinkedHashSet<>(List.of("a", "b", "c")))));
        assertTrue(flow.answer(new Answer.Choices(new LinkedHashSet<>(List.of("a", "b")))) instanceof
                AnswerResult.Accepted);
    }

    @Test
    void skip_onRequired_isRejected() {
        SurveyFlow flow = flow(single("q1", null));
        assertEquals(new AnswerResult.Invalid(AnswerResult.Reason.NOT_SKIPPABLE), flow.skip());
        assertEquals("q1", currentKey(flow));
    }

    @Test
    void skip_onOptional_recordsSkipped() {
        SurveyFlow flow = flow(text("q1", false), text("q2", true));
        assertTrue(flow.skip() instanceof AnswerResult.Accepted);
        assertEquals(new Answer.Skipped(), flow.answerFor("q1").orElseThrow());
        assertEquals("q2", currentKey(flow));
    }

    @Test
    void review_reachedAfterLastVisible() {
        SurveyFlow flow = flow(single("q1", null), single("q2", "answer(q1) == \"a\""));
        flow.answer(choice("b"));
        assertTrue(flow.current().isEmpty());
        assertTrue(flow.back());
        assertEquals("q1", currentKey(flow));
    }

    @Test
    void permissionCondition_usesPredicate() {
        Question gated = new Question("q2", QuestionType.TEXT, "Say", List.of(), false, 0, 0,
                "permission(\"vip\")");
        SurveyFlow without = flow(node -> false, single("q1", null), gated);
        without.answer(choice("a"));
        assertTrue(without.current().isEmpty());

        SurveyFlow with = flow(node -> node.equals("vip"), single("q1", null), gated);
        with.answer(choice("a"));
        assertEquals("q2", currentKey(with));
    }

    @Test
    void position_countsVisibleOnly() {
        SurveyFlow flow = flow(single("q1", null), single("q2", "answer(q1) == \"a\""), single("q3", null));
        assertEquals(1, flow.position());
        flow.answer(choice("b"));
        assertEquals(2, flow.position());
        assertEquals(2, flow.visibleCount());
    }

    @Test
    void step_advancesOnEveryMoveButNotOnRefusal() {
        SurveyFlow flow = flow(single("q1", null), text("q2", false));
        int start = flow.step();
        flow.answer(new Answer.Text("wrong type"));
        assertEquals(start, flow.step());
        flow.answer(choice("a"));
        assertEquals(start + 1, flow.step());
        flow.skip();
        assertEquals(start + 2, flow.step());
        flow.back();
        assertEquals(start + 3, flow.step());
    }

    @Test
    void answer_emptyChoicesOnOptionalMultiple_recordsSkipped() {
        Question optional = new Question("q1", QuestionType.MULTIPLE, "Pick some", AB, false, 0, 0, null);
        SurveyFlow flow = flow(optional, text("q2", true));
        assertTrue(flow.answer(new Answer.Choices(Set.of())) instanceof AnswerResult.Accepted);
        assertEquals(new Answer.Skipped(), flow.answerFor("q1").orElseThrow());
        assertEquals("q2", currentKey(flow));
    }

    // --- completeness: the last check before a response is saved ---------------------------

    @Test
    void isComplete_onlyOnceEveryShownQuestionIsAnswered() {
        SurveyFlow flow = flow(single("q1", null), text("q2", false));
        assertFalse(flow.isComplete());
        flow.answer(choice("a"));
        assertFalse(flow.isComplete());
        flow.skip();
        assertTrue(flow.isComplete());
    }

    @Test
    void isComplete_falseAfterGoingBackFromTheReview() {
        SurveyFlow flow = flow(single("q1", null), single("q2", null));
        flow.answer(choice("a"));
        flow.answer(choice("b"));
        assertTrue(flow.isComplete());
        flow.back();
        assertFalse(flow.isComplete());
    }

    @Test
    void isComplete_falseWhenAPermissionGainedOnTheReviewShowsAnUnansweredRequiredQuestion() {
        AtomicBoolean vip = new AtomicBoolean(false);
        SurveyFlow flow = flow(node -> vip.get(), single("q1", null), single("q2", "permission(\"vip\")"));
        flow.answer(choice("a"));
        assertTrue(flow.current().isEmpty());
        assertTrue(flow.isComplete());
        vip.set(true);
        assertFalse(flow.isComplete());
    }

    @Test
    void returnToUnanswered_movesTheReviewToAQuestionAPermissionNowShows() {
        AtomicBoolean vip = new AtomicBoolean(false);
        SurveyFlow flow = flow(node -> vip.get(), single("q1", null), single("q2", "permission(\"vip\")"));
        flow.answer(choice("a"));
        assertFalse(flow.returnToUnanswered());
        vip.set(true);
        int step = flow.step();

        assertTrue(flow.returnToUnanswered());

        assertEquals("q2", flow.current().orElseThrow().key());
        assertEquals(step + 1, flow.step());
        flow.answer(choice("b"));
        assertTrue(flow.isComplete());
        assertFalse(flow.returnToUnanswered());
    }

    @Test
    void returnToUnanswered_leavesAFlowThatIsStillOnAQuestionAlone() {
        SurveyFlow flow = flow(single("q1", null), single("q2", null));
        int step = flow.step();
        assertFalse(flow.returnToUnanswered());
        assertEquals("q1", flow.current().orElseThrow().key());
        assertEquals(step, flow.step());
    }

    @Test
    void isComplete_trueWhenEveryQuestionIsHidden() {
        SurveyFlow flow = flow(single("q1", "permission(\"vip\")"));
        assertTrue(flow.current().isEmpty());
        assertEquals(0, flow.visibleCount());
        assertTrue(flow.isComplete());
    }

    // --- text that only looks blank --------------------------------------------------------

    @Test
    void requiredText_refusesInvisibleWhitespace() {
        // String.isBlank() does not count no-break or zero-width spaces, so these would pass as answers.
        for (String invisible : List.of("\u00A0", "\u2007", "\u202F", "\u200B", "\uFEFF", " \u00A0\u200B\t", "\u3000")) {
            SurveyFlow flow = flow(text("q1", true));
            AnswerResult result = flow.answer(new Answer.Text(invisible));
            assertEquals(new AnswerResult.Invalid(AnswerResult.Reason.REQUIRED), result,
                    "accepted " + invisible.codePoints().mapToObj(Integer::toHexString).toList());
        }
    }

    @Test
    void optionalText_storesInvisibleWhitespaceAsSkipped() {
        SurveyFlow flow = flow(text("q1", false));
        assertTrue(flow.answer(new Answer.Text("\u200B\u00A0")) instanceof AnswerResult.Accepted);
        assertEquals(new Answer.Skipped(), flow.answers().get("q1"));
    }

    @Test
    void requiredText_acceptsTextAroundInvisibleSpaces() {
        SurveyFlow flow = flow(text("q1", true));
        assertTrue(flow.answer(new Answer.Text("\u00A0ok\u200B")) instanceof AnswerResult.Accepted);
    }

    // --- moves that are not allowed leave the flow where it was -----------------------------

    @Test
    void answeringOnTheReview_isRefusedAndDoesNotMove() {
        SurveyFlow flow = flow(single("q1", null));
        flow.answer(choice("a"));
        int step = flow.step();
        assertEquals(new AnswerResult.Invalid(AnswerResult.Reason.WRONG_TYPE), flow.answer(choice("b")));
        assertEquals(new AnswerResult.Invalid(AnswerResult.Reason.WRONG_TYPE), flow.skip());
        assertEquals(step, flow.step());
        assertEquals(choice("a"), flow.answers().get("q1"));
    }

    @Test
    void skippedAnswerToARequiredQuestion_isNotSkippable() {
        SurveyFlow flow = flow(single("q1", null));
        assertEquals(new AnswerResult.Invalid(AnswerResult.Reason.NOT_SKIPPABLE), flow.answer(new Answer.Skipped()));
        assertEquals("q1", currentKey(flow));
    }

    @Test
    void yesNo_acceptsOnlyYesOrNo() {
        Question q = new Question("q1", QuestionType.YES_NO, "Agree?",
                List.of(new Option("yes", "Yes"), new Option("no", "No")), true, 0, 0, null);
        assertEquals(new AnswerResult.Invalid(AnswerResult.Reason.NOT_AN_OPTION), flow(q).answer(choice("maybe")));
        assertEquals(new AnswerResult.Invalid(AnswerResult.Reason.WRONG_TYPE), flow(q).answer(new Answer.Text("yes")));
        assertTrue(flow(q).answer(choice("no")) instanceof AnswerResult.Accepted);
    }

    @Test
    void choices_withAnUnknownKey_areNotAnOption() {
        SurveyFlow flow = flow(multiple("q1", 1, 3));
        assertEquals(new AnswerResult.Invalid(AnswerResult.Reason.NOT_AN_OPTION),
                flow.answer(new Answer.Choices(Set.of("a", "zz"))));
        assertEquals("q1", currentKey(flow));
    }

    @Test
    void optionalTextOverTheLimit_isTooLong() {
        SurveyFlow flow = flow(text("q1", false));
        assertEquals(new AnswerResult.Invalid(AnswerResult.Reason.TOO_LONG),
                flow.answer(new Answer.Text("x".repeat(SurveyFlow.DEFAULT_TEXT_MAX + 1))));
    }
}
