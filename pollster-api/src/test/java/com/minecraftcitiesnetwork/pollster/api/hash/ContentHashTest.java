package com.minecraftcitiesnetwork.pollster.api.hash;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.minecraftcitiesnetwork.pollster.api.model.Option;
import com.minecraftcitiesnetwork.pollster.api.model.Question;
import com.minecraftcitiesnetwork.pollster.api.model.QuestionType;
import com.minecraftcitiesnetwork.pollster.api.model.Reward;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

class ContentHashTest {

    private static final List<Option> OPTIONS = List.of(new Option("a", "Alpha"), new Option("b", "Beta"));

    private static Question q1() {
        return new Question("q1", QuestionType.MULTIPLE, "Pick", OPTIONS, true, 1, 2, null);
    }

    private static Question q2(String showIf) {
        return new Question("q2", QuestionType.TEXT, "Why?", List.of(), false, 0, 0, showIf);
    }

    private static SurveyDefinition base(Question... questions) {
        return new SurveyDefinition("town-vote", "Name", "Desc", SurveyStatus.DRAFT, false, false, false,
                List.of(), List.of(questions));
    }

    private static SurveyDefinition base() {
        return base(q1(), q2("answer(q1) has \"a\""));
    }

    private static String hashWithQuestion(int index, UnaryOperator<Question> change) {
        SurveyDefinition s = base();
        List<Question> questions = new ArrayList<>(s.questions());
        questions.set(index, change.apply(questions.get(index)));
        return ContentHash.of(s.withQuestions(questions));
    }

    @Test
    void of_ignoresLockedOutFields() {
        SurveyDefinition s = base();
        SurveyDefinition changed = s.withName("Other").withDescription("Other desc").withStatus(SurveyStatus.OPEN)
                .withFeatured(true).withRequiresPermission(true).withRewards(List.of(new Reward.MessageReward("hi")));
        assertEquals(ContentHash.of(s), ContentHash.of(changed));
    }

    @Test
    void of_returns64LowercaseHexChars() {
        assertTrue(ContentHash.of(base()).matches("[0-9a-f]{64}"));
    }

    @Test
    void of_changesWithQuestionText() {
        assertNotEquals(ContentHash.of(base()), hashWithQuestion(0,
                q -> new Question(q.key(), q.type(), "Pick!", q.options(), q.required(), q.min(), q.max(), q.showIf())));
    }

    @Test
    void of_changesWithOptionOrder() {
        assertNotEquals(ContentHash.of(base()), hashWithQuestion(0,
                q -> new Question(q.key(), q.type(), q.text(), List.of(OPTIONS.get(1), OPTIONS.get(0)), q.required(),
                        q.min(), q.max(), q.showIf())));
    }

    @Test
    void of_changesWithShowIf() {
        assertNotEquals(ContentHash.of(base()), hashWithQuestion(1,
                q -> new Question(q.key(), q.type(), q.text(), q.options(), q.required(), q.min(), q.max(),
                        "answer(q1) has \"b\"")));
    }

    @Test
    void of_changesWithRequired() {
        assertNotEquals(ContentHash.of(base()), hashWithQuestion(0,
                q -> new Question(q.key(), q.type(), q.text(), q.options(), false, q.min(), q.max(), q.showIf())));
    }

    @Test
    void of_changesWithMinMax() {
        assertNotEquals(ContentHash.of(base()), hashWithQuestion(0,
                q -> new Question(q.key(), q.type(), q.text(), q.options(), q.required(), 2, q.max(), q.showIf())));
        assertNotEquals(ContentHash.of(base()), hashWithQuestion(0,
                q -> new Question(q.key(), q.type(), q.text(), q.options(), q.required(), q.min(), 1, q.showIf())));
    }

    @Test
    void of_changesWithAnonymous() {
        SurveyDefinition s = base();
        SurveyDefinition anonymous = s.withAnonymous(true);
        assertNotEquals(ContentHash.of(s), ContentHash.of(anonymous));
    }

    @Test
    void of_treatsWhitespaceInShowIfAsSame() {
        SurveyDefinition tight = base(q1(), q2("answer(q1) has \"a\""));
        SurveyDefinition loose = base(q1(), q2("answer( q1 )   has   \"a\""));
        assertEquals(ContentHash.of(tight), ContentHash.of(loose));
    }

    @Test
    void of_isStable() {
        assertEquals("6dda72673e2daf83923e42ccb6ffdc6a9412a95f09a9bec46b752dc600a6a9f8", ContentHash.of(base()));
    }

    // --- one test per hashed field --------------------------------------------------------------

    private static Question copy(Question q, String key, QuestionType type, String text, List<Option> options) {
        return new Question(key, type, text, options, q.required(), q.min(), q.max(), q.showIf());
    }

    private static String hashWithShowIf(String showIf) {
        return ContentHash.of(base(q1(), q2(showIf)));
    }

    @Test
    void of_changesWithQuestionKey() {
        assertNotEquals(ContentHash.of(base()), hashWithQuestion(0, q -> copy(q, "q0", q.type(), q.text(), q.options())));
    }

    @Test
    void of_changesWithQuestionType() {
        assertNotEquals(ContentHash.of(base()),
                hashWithQuestion(0, q -> copy(q, q.key(), QuestionType.SINGLE, q.text(), q.options())));
    }

    @Test
    void of_changesWithMinAlone() {
        assertNotEquals(ContentHash.of(base()), hashWithQuestion(0,
                q -> new Question(q.key(), q.type(), q.text(), q.options(), q.required(), 0, q.max(), q.showIf())));
    }

    @Test
    void of_changesWithMaxAlone() {
        assertNotEquals(ContentHash.of(base()), hashWithQuestion(0,
                q -> new Question(q.key(), q.type(), q.text(), q.options(), q.required(), q.min(), 0, q.showIf())));
    }

    @Test
    void of_changesWithOptionKey() {
        assertNotEquals(ContentHash.of(base()), hashWithQuestion(0, q -> copy(q, q.key(), q.type(), q.text(),
                List.of(new Option("x", "Alpha"), OPTIONS.get(1)))));
    }

    @Test
    void of_changesWithOptionLabel() {
        assertNotEquals(ContentHash.of(base()), hashWithQuestion(0, q -> copy(q, q.key(), q.type(), q.text(),
                List.of(new Option("a", "Alpha!"), OPTIONS.get(1)))));
    }

    @Test
    void of_changesWithAnAddedOption() {
        assertNotEquals(ContentHash.of(base()), hashWithQuestion(0, q -> copy(q, q.key(), q.type(), q.text(),
                List.of(OPTIONS.get(0), OPTIONS.get(1), new Option("c", "Gamma")))));
    }

    @Test
    void of_changesWithARemovedOption() {
        assertNotEquals(ContentHash.of(base()), hashWithQuestion(0, q -> copy(q, q.key(), q.type(), q.text(),
                List.of(OPTIONS.get(0)))));
    }

    @Test
    void of_changesWithQuestionOrder() {
        Question a = new Question("a", QuestionType.TEXT, "A?", List.of(), false, 0, 0, null);
        Question b = new Question("b", QuestionType.TEXT, "B?", List.of(), false, 0, 0, null);
        assertNotEquals(ContentHash.of(base(a, b)), ContentHash.of(base(b, a)));
    }

    @Test
    void of_changesWithAnAddedQuestion() {
        Question extra = new Question("q3", QuestionType.TEXT, "More?", List.of(), false, 0, 0, null);
        assertNotEquals(ContentHash.of(base()), ContentHash.of(base(q1(), q2("answer(q1) has \"a\""), extra)));
    }

    @Test
    void of_changesWhenAShowIfIsAddedOrRemoved() {
        assertNotEquals(hashWithShowIf(null), hashWithShowIf("answer(q1) has \"a\""));
    }

    @Test
    void of_changesWithTheShowIfOperator() {
        assertNotEquals(hashWithShowIf("answer(q1) == \"a\""), hashWithShowIf("answer(q1) != \"a\""));
        assertNotEquals(hashWithShowIf("answer(q1) == \"a\""), hashWithShowIf("answer(q1) has \"a\""));
        assertNotEquals(hashWithShowIf("answer(q1) == \"a\""), hashWithShowIf("answer(q1) in [\"a\"]"));
        assertNotEquals(hashWithShowIf("answer(q1) == \"a\""), hashWithShowIf("not answer(q1) == \"a\""));
    }

    @Test
    void of_changesWithTheShowIfCombinator() {
        assertNotEquals(hashWithShowIf("permission(\"a\") and permission(\"b\")"),
                hashWithShowIf("permission(\"a\") or permission(\"b\")"));
    }

    @Test
    void of_changesWithShowIfGroupingThatChangesMeaning() {
        assertNotEquals(hashWithShowIf("permission(\"a\") or permission(\"b\") and permission(\"c\")"),
                hashWithShowIf("(permission(\"a\") or permission(\"b\")) and permission(\"c\")"));
    }

    @Test
    void of_changesWithInListOrder() {
        assertNotEquals(hashWithShowIf("answer(q1) in [\"a\", \"b\"]"), hashWithShowIf("answer(q1) in [\"b\", \"a\"]"));
    }

    @Test
    void of_changesWithThePermissionNode() {
        assertNotEquals(hashWithShowIf("permission(\"a\")"), hashWithShowIf("permission(\"b\")"));
    }

    @Test
    void of_changesWithTheShowIfValueCase() {
        // Option keys compare case-sensitively, so the hash must too.
        assertNotEquals(hashWithShowIf("answer(q1) == \"a\""), hashWithShowIf("answer(q1) == \"A\""));
    }

    @Test
    void of_treatsRedundantParenthesesInShowIfAsSame() {
        assertEquals(hashWithShowIf("answer(q1) has \"a\""), hashWithShowIf("((answer(q1) has \"a\"))"));
    }

    @Test
    void of_hashesAnUnparsableShowIfByItsRawText() {
        assertNotEquals(hashWithShowIf("answer(q1) =="), hashWithShowIf("answer(q1)  =="));
        assertNotEquals(hashWithShowIf("answer(q1) =="), hashWithShowIf(null));
    }

    @Test
    void of_keepsFieldBoundaries() {
        Question split1 = new Question("q", QuestionType.SINGLE, "T",
                List.of(new Option("a", "bc"), new Option("d", "e")), true, 1, 0, null);
        Question split2 = new Question("q", QuestionType.SINGLE, "T",
                List.of(new Option("ab", "c"), new Option("d", "e")), true, 1, 0, null);
        assertNotEquals(ContentHash.of(base(split1)), ContentHash.of(base(split2)));
    }

    @Test
    void of_keepsOptionsWithTheirQuestion() {
        Question first = new Question("x", QuestionType.SINGLE, "T", OPTIONS, true, 1, 0, null);
        Question second = new Question("y", QuestionType.SINGLE, "T", List.of(new Option("c", "Gamma")), true, 1, 0,
                null);
        Question firstShort = new Question("x", QuestionType.SINGLE, "T", List.of(OPTIONS.get(0)), true, 1, 0, null);
        Question secondLong = new Question("y", QuestionType.SINGLE, "T",
                List.of(OPTIONS.get(1), new Option("c", "Gamma")), true, 1, 0, null);
        assertNotEquals(ContentHash.of(base(first, second)), ContentHash.of(base(firstShort, secondLong)));
    }

    // --- fields left out on purpose -------------------------------------------------------------

    @Test
    void of_ignoresName() {
        assertEquals(ContentHash.of(base()),
                ContentHash.of(base().withName("Other")));
    }

    @Test
    void of_ignoresDescription() {
        assertEquals(ContentHash.of(base()),
                ContentHash.of(base().withDescription("Other")));
    }

    @Test
    void of_ignoresStatus() {
        for (SurveyStatus status : SurveyStatus.values()) {
            assertEquals(ContentHash.of(base()),
                    ContentHash.of(base().withStatus(status)), status.name());
        }
    }

    @Test
    void of_ignoresFeatured() {
        assertEquals(ContentHash.of(base()),
                ContentHash.of(base().withFeatured(true)));
    }

    @Test
    void of_ignoresRequiresPermission() {
        assertEquals(ContentHash.of(base()),
                ContentHash.of(base().withRequiresPermission(true)));
    }

    @Test
    void of_ignoresRewards() {
        assertEquals(ContentHash.of(base()),
                ContentHash.of(base().withRewards(List.of(new Reward.CommandReward("give %player% diamond 1")))));
    }

    @Test
    void of_ignoresSurveyId() {
        assertEquals(ContentHash.of(base()),
                ContentHash.of(base().withId("other-id")));
    }

    @Test
    void of_ignoresOptionsSuppliedForYesNo() {
        // YES_NO options are fixed by the record, so supplied ones never reach the hash.
        Question plain = new Question("q", QuestionType.YES_NO, "Sure?", List.of(), true, 1, 0, null);
        Question odd = new Question("q", QuestionType.YES_NO, "Sure?", List.of(new Option("x", "X")), true, 1, 0,
                null);
        assertEquals(ContentHash.of(base(plain)), ContentHash.of(base(odd)));
    }

    // --- stability --------------------------------------------------------------------------------

    @Test
    void of_isTheSameForRepeatedCallsAndEqualDefinitions() {
        assertEquals(ContentHash.of(base()), ContentHash.of(base()));
        SurveyDefinition s = base();
        assertEquals(ContentHash.of(s), ContentHash.of(s));
    }

    @Test
    void of_hashesASurveyWithNoQuestions() {
        assertTrue(ContentHash.of(base(new Question[0])).matches("[0-9a-f]{64}"));
        assertNotEquals(ContentHash.of(base(new Question[0])), ContentHash.of(base()));
    }
}
