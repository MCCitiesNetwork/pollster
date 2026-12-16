package com.minecraftcitiesnetwork.pollster.api.condition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.minecraftcitiesnetwork.pollster.api.condition.Condition.*;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import com.minecraftcitiesnetwork.pollster.api.flow.Answer;
import org.junit.jupiter.api.Test;

class ConditionParserTest {

    private static ConditionParseException fails(String source) {
        return assertThrows(ConditionParseException.class, () -> ConditionParser.parse(source));
    }

    @Test
    void parse_equals() throws Exception {
        assertEquals(new Equals("party", "ger", 1), ConditionParser.parse("answer(party) == \"ger\""));
    }

    @Test
    void parse_notEquals() throws Exception {
        assertEquals(new NotEquals("party", "ger", 1), ConditionParser.parse("answer(party) != \"ger\""));
    }

    @Test
    void parse_precedence() throws Exception {
        Condition parsed = ConditionParser.parse(
                "answer(a) == \"x\" or answer(b) == \"y\" and not permission(\"p\")");
        assertEquals(
                new Or(
                        new Equals("a", "x", 1),
                        new And(new Equals("b", "y", 21), new Not(new HasPermission("p", 46)))),
                parsed);
    }

    @Test
    void parse_parentheses() throws Exception {
        Condition parsed = ConditionParser.parse("(answer(a) answered or answer(b) answered) and answer(c) answered");
        assertEquals(
                new And(new Or(new Answered("a", 2), new Answered("b", 24)), new Answered("c", 48)), parsed);
    }

    @Test
    void parse_inList() throws Exception {
        assertEquals(
                new In("q", List.of("a", "b"), 1), ConditionParser.parse("answer(q) in [\"a\", \"b\"]"));
    }

    @Test
    void parse_has() throws Exception {
        assertEquals(new Has("issues", "tax", 1), ConditionParser.parse("answer(issues) has \"tax\""));
    }

    @Test
    void parse_answered() throws Exception {
        assertEquals(new Answered("q", 1), ConditionParser.parse("answer(q) answered"));
    }

    @Test
    void parse_hyphenatedKey() throws Exception {
        assertEquals(new Answered("party-reason", 1), ConditionParser.parse("answer(party-reason) answered"));
    }

    @Test
    void parse_doubleNot() throws Exception {
        assertEquals(
                new Not(new Not(new HasPermission("p", 9))), ConditionParser.parse("not not permission(\"p\")"));
    }

    @Test
    void parse_escapedQuote() throws Exception {
        assertEquals(
                new Equals("q", "say \"hi\"", 1), ConditionParser.parse("answer(q) == \"say \\\"hi\\\"\""));
    }

    @Test
    void parse_escapedBackslash() throws Exception {
        assertEquals(new Equals("q", "a\\b", 1), ConditionParser.parse("answer(q) == \"a\\\\b\""));
    }

    @Test
    void parse_reportsColumn() {
        ConditionParseException e = fails("answer(q) == ");
        assertEquals(13, e.column());
    }

    @Test
    void parse_messageIncludesColumn() {
        ConditionParseException e = fails("answer(q == \"a\"");
        assertEquals("Expected ')' at column 10", e.getMessage());
    }

    @Test
    void parse_rejectsUnknownOperator() {
        assertEquals(11, fails("answer(q) >= \"a\"").column());
    }

    @Test
    void parse_rejectsTrailingInput() {
        assertEquals(20, fails("answer(q) answered answered").column());
    }

    @Test
    void parse_rejectsEmptyInList() {
        fails("answer(q) in []");
    }

    @Test
    void parse_rejectsUnterminatedString() {
        assertEquals(14, fails("answer(q) == \"abc").column());
    }

    @Test
    void parse_rejectsBlank() {
        fails("   ");
    }

    @Test
    void parse_rejectsAnsweredWithValue() {
        fails("answer(q) answered \"a\"");
    }

    @Test
    void parse_rejectsUnbalancedParenthesis() {
        fails("(answer(q) answered");
    }

    @Test
    void parse_rejectsNestingDeeperThan32() {
        String deep = "(".repeat(40) + "permission(\"a.b\")" + ")".repeat(40);
        fails(deep);
        String nots = "not ".repeat(40) + "permission(\"a.b\")";
        fails(nots);
    }

    @Test
    void parse_acceptsNestingAtTheLimit() throws Exception {
        String ok = "(".repeat(32) + "permission(\"a.b\")" + ")".repeat(32);
        ConditionParser.parse(ok);
    }

    // --- long chains: a hand-edited file must get a clean error, never a stack overflow ---------

    private static String chain(String operator, int terms) {
        return chain(operator, terms, "permission(\"a\")");
    }

    private static String chain(String operator, int terms, String term) {
        return String.join(" " + operator + " ", Collections.nCopies(terms, term));
    }

    @Test
    void parse_refusesAnOrChainLongerThanTheTermLimit() {
        // and/or chains build one tree level per term; the nesting limit alone did not bound them.
        fails(chain("or", 50_000));
        fails(chain("and", 50_000));
        fails(chain("or", ConditionParser.MAX_TERMS + 1));
    }

    @Test
    void parse_refusesTooManyTermsSpreadOverParentheses() {
        fails(chain("or", ConditionParser.MAX_TERMS + 1, "(permission(\"a\") and answer(q) answered)"));
    }

    @Test
    void parse_acceptsAChainAtTheTermLimitAndEveryWalkOfItWorks() throws ConditionParseException {
        Condition condition = ConditionParser.parse(chain("or", ConditionParser.MAX_TERMS));
        assertEquals(Map.of(), condition.references());
        ConditionContext nobody = new ConditionContext() {
            @Override
            public Optional<Answer> answer(String key) {
                return Optional.empty();
            }

            @Override
            public boolean hasPermission(String node) {
                return false;
            }
        };
        assertEquals(false, condition.evaluate(nobody));
    }

    @Test
    void parse_reportsTheColumnOfTheFirstTermOverTheLimit() {
        String source = chain("or", ConditionParser.MAX_TERMS + 1);
        int column = source.lastIndexOf("permission") + 1;
        assertEquals(column, fails(source).column());
    }

    // --- error columns: every lexer and parser failure points at the offending spot -------------

    @Test
    void parse_reportsColumnOneForEmptyInput() {
        assertEquals(1, fails("").column());
        assertEquals(1, fails("   ").column());
    }

    @Test
    void parse_reportsTheColumnOfAnUnknownCharacter() {
        assertEquals(18, fails("answer(q) == \"a\" & answer(q) answered").column());
    }

    @Test
    void parse_reportsTheColumnOfALoneBang() {
        assertEquals(11, fails("answer(q) ! \"a\"").column());
    }

    @Test
    void parse_reportsTheColumnOfASingleEquals() {
        assertEquals(11, fails("answer(q) = \"a\"").column());
    }

    @Test
    void parse_reportsTheOpeningQuoteOfAStringEndingInABackslash() {
        assertEquals(14, fails("answer(q) == \"abc\\").column());
    }

    @Test
    void parse_reportsTheColumnOfAnUnknownEscape() {
        assertEquals(16, fails("answer(q) == \"a\\n\"").column());
    }

    @Test
    void parse_reportsEndOfInputAfterAnUnclosedParenthesis() {
        assertEquals(20, fails("(answer(q) answered").column());
    }

    @Test
    void parse_reportsTheColumnOfAStrayClosingParenthesis() {
        assertEquals(19, fails("answer(q) answered)").column());
    }

    @Test
    void parse_reportsTheColumnOfEmptyParentheses() {
        assertEquals(2, fails("()").column());
    }

    @Test
    void parse_reportsTheColumnOfAnUnknownWordAtTheStart() {
        assertEquals(1, fails("foo").column());
    }

    @Test
    void parse_reportsTheColumnOfAnUnknownWordBetweenTerms() {
        assertEquals(18, fails("answer(q) == \"a\" xor answer(q) == \"b\"").column());
    }

    @Test
    void parse_reportsTheColumnOfALeadingBinaryOperator() {
        assertEquals(1, fails("and answer(q) answered").column());
    }

    @Test
    void parse_reportsEndOfInputAfterADanglingAnd() {
        assertEquals(23, fails("answer(q) answered and").column());
    }

    @Test
    void parse_reportsEndOfInputAfterADanglingNot() {
        assertEquals(4, fails("not").column());
    }

    @Test
    void parse_treatsKeywordsAsCaseSensitive() {
        assertEquals(1, fails("ANSWER(q) answered").column());
        assertEquals(11, fails("answer(q) AND answer(q) answered").column());
    }

    @Test
    void parse_reportsTheColumnOfAQuotedQuestionKey() {
        assertEquals(8, fails("answer(\"q\") answered").column());
    }

    @Test
    void parse_reportsTheColumnOfAKeywordUsedAsQuestionKey() {
        assertEquals(8, fails("answer(and) answered").column());
    }

    @Test
    void parse_reportsTheColumnOfANonAsciiQuestionKey() {
        assertEquals(8, fails("answer(é) answered").column());
    }

    @Test
    void parse_reportsTheColumnOfAMissingOperator() {
        assertEquals(10, fails("answer(q)").column());
    }

    @Test
    void parse_reportsTheColumnOfAnUnquotedPermissionNode() {
        assertEquals(12, fails("permission(a)").column());
    }

    @Test
    void parse_reportsTheColumnOfAPermissionWithoutParentheses() {
        assertEquals(12, fails("permission \"a\"").column());
    }

    @Test
    void parse_reportsTheColumnOfAnInWithoutBrackets() {
        assertEquals(14, fails("answer(q) in \"a\"").column());
    }

    @Test
    void parse_reportsTheColumnOfATrailingCommaInAList() {
        assertEquals(19, fails("answer(q) in [\"a\",]").column());
    }

    @Test
    void parse_reportsEndOfInputAfterAnUnclosedList() {
        assertEquals(23, fails("answer(q) in [\"a\", \"b\"").column());
    }

    @Test
    void parse_reportsTheColumnOfAnUnquotedComparisonValue() {
        assertEquals(14, fails("answer(q) == a").column());
    }

    // --- accepted shapes ----------------------------------------------------------------------

    @Test
    void parse_acceptsASingleValueInList() throws Exception {
        assertEquals(new In("q", List.of("a"), 1), ConditionParser.parse("answer(q) in [\"a\"]"));
    }

    @Test
    void parse_acceptsAnEmptyStringValue() throws Exception {
        assertEquals(new Equals("q", "", 1), ConditionParser.parse("answer(q) == \"\""));
    }

    @Test
    void parse_keepsKeywordsInsideStringsAsText() throws Exception {
        assertEquals(new Equals("q", "and or not", 1), ConditionParser.parse("answer(q) == \"and or not\""));
    }

    @Test
    void parse_chainsOrToTheLeft() throws Exception {
        assertEquals(
                new Or(new Or(new HasPermission("a", 1), new HasPermission("b", 20)), new HasPermission("c", 39)),
                ConditionParser.parse("permission(\"a\") or permission(\"b\") or permission(\"c\")"));
    }

    @Test
    void parse_chainsAndToTheLeft() throws Exception {
        assertEquals(
                new And(new And(new HasPermission("a", 1), new HasPermission("b", 21)), new HasPermission("c", 41)),
                ConditionParser.parse("permission(\"a\") and permission(\"b\") and permission(\"c\")"));
    }

    @Test
    void parse_notAppliesToAParenthesisedGroup() throws Exception {
        assertEquals(
                new Not(new Or(new HasPermission("a", 6), new HasPermission("b", 25))),
                ConditionParser.parse("not (permission(\"a\") or permission(\"b\"))"));
    }

    @Test
    void parse_acceptsWhitespaceInsideTheAnswerCall() throws Exception {
        assertEquals(new Answered("q", 1), ConditionParser.parse("answer( q )\tanswered"));
    }

    @Test
    void parse_inValuesCannotBeChangedAfterParsing() throws Exception {
        In in = (In) ConditionParser.parse("answer(q) in [\"a\", \"b\"]");
        assertThrows(UnsupportedOperationException.class, () -> in.values().add("c"));
    }
}
