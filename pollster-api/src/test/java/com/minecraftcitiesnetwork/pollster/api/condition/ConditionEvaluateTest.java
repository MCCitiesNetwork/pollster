package com.minecraftcitiesnetwork.pollster.api.condition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.minecraftcitiesnetwork.pollster.api.flow.Answer;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ConditionEvaluateTest {

    private static ConditionContext ctx(Map<String, Answer> answers, Set<String> permissions) {
        return new ConditionContext() {
            @Override
            public Optional<Answer> answer(String questionKey) {
                return Optional.ofNullable(answers.get(questionKey));
            }

            @Override
            public boolean hasPermission(String node) {
                return permissions.contains(node);
            }
        };
    }

    private static ConditionContext ctx(Map<String, Answer> answers) {
        return ctx(answers, Set.of());
    }

    private static boolean eval(String expression, ConditionContext ctx) throws ConditionParseException {
        return ConditionParser.parse(expression).evaluate(ctx);
    }

    @Test
    void evaluate_equalsChoice() throws Exception {
        ConditionContext ctx = ctx(Map.of("party", new Answer.Choice("ger")));
        assertTrue(eval("answer(party) == \"ger\"", ctx));
        assertFalse(eval("answer(party) == \"fra\"", ctx));
    }

    @Test
    void evaluate_equalsTextIgnoresCase() throws Exception {
        assertTrue(eval("answer(q) == \"yes\"", ctx(Map.of("q", new Answer.Text("Yes")))));
    }

    @Test
    void evaluate_notEqualsFalseWhenUnanswered() throws Exception {
        assertFalse(eval("answer(q) != \"a\"", ctx(Map.of())));
        assertTrue(eval("answer(q) != \"a\"", ctx(Map.of("q", new Answer.Choice("b")))));
    }

    @Test
    void evaluate_skippedIsUnanswered() throws Exception {
        ConditionContext ctx = ctx(Map.of("q", new Answer.Skipped()));
        assertFalse(eval("answer(q) answered", ctx));
        assertFalse(eval("answer(q) != \"a\"", ctx));
    }

    @Test
    void evaluate_answeredTrueWhenAnswered() throws Exception {
        assertTrue(eval("answer(q) answered", ctx(Map.of("q", new Answer.Text("x")))));
    }

    @Test
    void evaluate_hasOnChoices() throws Exception {
        ConditionContext ctx = ctx(Map.of("q", new Answer.Choices(new LinkedHashSet<>(Set.of("a", "b")))));
        assertTrue(eval("answer(q) has \"a\"", ctx));
        assertFalse(eval("answer(q) has \"c\"", ctx));
    }

    @Test
    void evaluate_inList() throws Exception {
        ConditionContext ctx = ctx(Map.of("q", new Answer.Choice("b")));
        assertTrue(eval("answer(q) in [\"a\", \"b\"]", ctx));
        assertFalse(eval("answer(q) in [\"a\", \"c\"]", ctx));
    }

    @Test
    void evaluate_permission() throws Exception {
        assertTrue(eval("permission(\"x.y\")", ctx(Map.of(), Set.of("x.y"))));
        assertFalse(eval("permission(\"x.y\")", ctx(Map.of())));
    }

    @Test
    void evaluate_combinators() throws Exception {
        ConditionContext ctx = ctx(Map.of("q", new Answer.Choice("a")));
        assertTrue(eval("not answer(q) == \"b\" and answer(q) == \"a\"", ctx));
        assertTrue(eval("answer(q) == \"b\" or answer(q) == \"a\"", ctx));
    }

    @Test
    void references_collectsQuestionsAndValues() throws Exception {
        Condition c = ConditionParser.parse(
                "answer(a) == \"x\" and (answer(b) in [\"y\", \"z\"] or not answer(a) != \"w\") and answer(c) answered");
        assertEquals(Map.of("a", Set.of("x", "w"), "b", Set.of("y", "z"), "c", Set.of()), c.references());
    }

    // --- combinators: full truth tables -------------------------------------------------------

    private static final String TRUE = "permission(\"t\")";
    private static final String FALSE = "permission(\"f\")";

    private static ConditionContext onlyT() {
        return ctx(Map.of(), Set.of("t"));
    }

    @Test
    void evaluate_andIsTrueOnlyWhenBothSidesAre() throws Exception {
        assertTrue(eval(TRUE + " and " + TRUE, onlyT()));
        assertFalse(eval(TRUE + " and " + FALSE, onlyT()));
        assertFalse(eval(FALSE + " and " + TRUE, onlyT()));
        assertFalse(eval(FALSE + " and " + FALSE, onlyT()));
    }

    @Test
    void evaluate_orIsTrueWhenEitherSideIs() throws Exception {
        assertTrue(eval(TRUE + " or " + TRUE, onlyT()));
        assertTrue(eval(TRUE + " or " + FALSE, onlyT()));
        assertTrue(eval(FALSE + " or " + TRUE, onlyT()));
        assertFalse(eval(FALSE + " or " + FALSE, onlyT()));
    }

    @Test
    void evaluate_notInverts() throws Exception {
        assertFalse(eval("not " + TRUE, onlyT()));
        assertTrue(eval("not " + FALSE, onlyT()));
        assertTrue(eval("not not " + TRUE, onlyT()));
    }

    @Test
    void evaluate_andBindsTighterThanOr() throws Exception {
        // true or (false and false) is true; (true or false) and false would be false.
        assertTrue(eval(TRUE + " or " + FALSE + " and " + FALSE, onlyT()));
    }

    @Test
    void evaluate_parenthesesOverridePrecedence() throws Exception {
        assertFalse(eval("(" + TRUE + " or " + FALSE + ") and " + FALSE, onlyT()));
    }

    @Test
    void evaluate_permissionMatchesTheExactNode() throws Exception {
        ConditionContext ctx = ctx(Map.of(), Set.of("pollster.vip"));
        assertFalse(eval("permission(\"pollster\")", ctx));
        assertFalse(eval("permission(\"pollster.VIP\")", ctx));
    }

    // --- single choice (SINGLE and YES_NO answers) --------------------------------------------

    @Test
    void evaluate_choiceComparesOptionKeysCaseSensitively() throws Exception {
        ConditionContext ctx = ctx(Map.of("party", new Answer.Choice("ger")));
        assertFalse(eval("answer(party) == \"GER\"", ctx));
        assertTrue(eval("answer(party) != \"GER\"", ctx));
        assertFalse(eval("answer(party) in [\"GER\"]", ctx));
    }

    @Test
    void evaluate_notEqualsIsFalseForTheSameChoice() throws Exception {
        assertFalse(eval("answer(q) != \"a\"", ctx(Map.of("q", new Answer.Choice("a")))));
    }

    @Test
    void evaluate_yesNoAnswerComparesItsKey() throws Exception {
        ConditionContext ctx = ctx(Map.of("agree", new Answer.Choice("yes")));
        assertTrue(eval("answer(agree) == \"yes\"", ctx));
        assertFalse(eval("answer(agree) == \"no\"", ctx));
        assertFalse(eval("answer(agree) == \"Yes\"", ctx));
        assertTrue(eval("answer(agree) != \"no\"", ctx));
    }

    @Test
    void evaluate_hasIsFalseOnASingleChoice() throws Exception {
        assertFalse(eval("answer(q) has \"a\"", ctx(Map.of("q", new Answer.Choice("a")))));
    }

    // --- multiple choice ------------------------------------------------------------------------

    @Test
    void evaluate_equalityAndInAreFalseOnAMultipleAnswer() throws Exception {
        ConditionContext ctx = ctx(Map.of("q", new Answer.Choices(new LinkedHashSet<>(List.of("a")))));
        assertFalse(eval("answer(q) == \"a\"", ctx));
        assertFalse(eval("answer(q) != \"a\"", ctx));
        assertFalse(eval("answer(q) != \"b\"", ctx));
        assertFalse(eval("answer(q) in [\"a\", \"b\"]", ctx));
    }

    @Test
    void evaluate_hasComparesOptionKeysCaseSensitively() throws Exception {
        ConditionContext ctx = ctx(Map.of("q", new Answer.Choices(new LinkedHashSet<>(List.of("tax")))));
        assertFalse(eval("answer(q) has \"TAX\"", ctx));
    }

    @Test
    void evaluate_answeredIsTrueForAMultipleAnswer() throws Exception {
        assertTrue(eval("answer(q) answered",
                ctx(Map.of("q", new Answer.Choices(new LinkedHashSet<>(List.of("a", "b")))))));
    }

    // --- text ------------------------------------------------------------------------------------

    @Test
    void evaluate_textNotEqualsIgnoresCase() throws Exception {
        ConditionContext ctx = ctx(Map.of("q", new Answer.Text("Yes")));
        assertFalse(eval("answer(q) != \"YES\"", ctx));
        assertTrue(eval("answer(q) != \"no\"", ctx));
    }

    @Test
    void evaluate_textInIgnoresCase() throws Exception {
        ConditionContext ctx = ctx(Map.of("q", new Answer.Text("Oakridge")));
        assertTrue(eval("answer(q) in [\"pinewood\", \"OAKRIDGE\"]", ctx));
        assertFalse(eval("answer(q) in [\"pinewood\"]", ctx));
    }

    @Test
    void evaluate_textEqualsIsExactApartFromCase() throws Exception {
        ConditionContext ctx = ctx(Map.of("q", new Answer.Text("yes ")));
        assertFalse(eval("answer(q) == \"yes\"", ctx));
    }

    @Test
    void evaluate_hasIsFalseOnText() throws Exception {
        assertFalse(eval("answer(q) has \"a\"", ctx(Map.of("q", new Answer.Text("a")))));
    }

    // --- unanswered and skipped ------------------------------------------------------------------

    @Test
    void evaluate_everyComparisonIsFalseWhenUnanswered() throws Exception {
        ConditionContext ctx = ctx(Map.of());
        assertFalse(eval("answer(q) == \"a\"", ctx));
        assertFalse(eval("answer(q) != \"a\"", ctx));
        assertFalse(eval("answer(q) in [\"a\"]", ctx));
        assertFalse(eval("answer(q) has \"a\"", ctx));
        assertFalse(eval("answer(q) answered", ctx));
    }

    @Test
    void evaluate_everyComparisonIsFalseWhenSkipped() throws Exception {
        ConditionContext ctx = ctx(Map.of("q", new Answer.Skipped()));
        assertFalse(eval("answer(q) == \"a\"", ctx));
        assertFalse(eval("answer(q) in [\"a\"]", ctx));
        assertFalse(eval("answer(q) has \"a\"", ctx));
    }

    @Test
    void evaluate_notOfAnUnansweredComparisonIsTrue() throws Exception {
        assertTrue(eval("not answer(q) == \"a\"", ctx(Map.of())));
        assertTrue(eval("not answer(q) answered", ctx(Map.of("q", new Answer.Skipped()))));
    }

    @Test
    void evaluate_answerToAnotherQuestionDoesNotLeak() throws Exception {
        assertFalse(eval("answer(q) == \"a\"", ctx(Map.of("other", new Answer.Choice("a")))));
    }

    // --- references ------------------------------------------------------------------------------

    @Test
    void references_isEmptyForPermissionOnlyConditions() throws Exception {
        assertEquals(Map.of(), ConditionParser.parse("permission(\"a\") and not permission(\"b\")").references());
    }

    @Test
    void references_includesHasValues() throws Exception {
        assertEquals(Map.of("q", Set.of("x", "y")),
                ConditionParser.parse("answer(q) has \"x\" or answer(q) == \"y\"").references());
    }
}
