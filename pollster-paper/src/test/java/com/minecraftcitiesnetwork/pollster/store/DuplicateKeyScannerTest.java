package com.minecraftcitiesnetwork.pollster.store;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DuplicateKeyScannerTest {

    private static Optional<String> scan(String yaml) {
        return DuplicateKeyScanner.findDuplicate(yaml.lines().toList());
    }

    private static void assertDuplicate(String key, int line, String yaml) {
        assertEquals(Optional.of("Duplicate key \"" + key + "\" on line " + line + "."), scan(yaml));
    }

    private static void assertNoDuplicate(String yaml) {
        assertEquals(Optional.empty(), scan(yaml));
    }

    @Test
    void topLevelRepeatIsFound() {
        assertDuplicate("status", 3, """
                name: Poll
                status: DRAFT
                status: OPEN
                """);
    }

    @Test
    void repeatInsideANestedMappingIsFound() {
        assertDuplicate("key", 4, """
                outer:
                  inner:
                    key: a
                    key: b
                """);
    }

    @Test
    void sameKeyInSiblingMappingsIsAllowed() {
        assertNoDuplicate("""
                first:
                  key: a
                second:
                  key: b
                """);
    }

    @Test
    void sameKeyInParentAndChildIsAllowed() {
        assertNoDuplicate("""
                key:
                  key: a
                """);
    }

    @Test
    void outerKeyRepeatedAfterANestedBlockIsFound() {
        assertDuplicate("status", 4, """
                status: DRAFT
                rewards:
                  money: 5
                status: OPEN
                """);
    }

    @Test
    void sameKeyInSeparateListItemsIsAllowed() {
        assertNoDuplicate("""
                questions:
                  - key: one
                    text: A
                  - key: two
                    text: B
                """);
    }

    @Test
    void repeatWithinOneListItemIsFound() {
        assertDuplicate("key", 3, """
                questions:
                  - key: one
                    key: two
                """);
    }

    @Test
    void repeatInsideANestedListItemIsFound() {
        assertDuplicate("id", 5, """
                questions:
                  - key: one
                    options:
                      - id: a
                        id: b
                """);
    }

    @Test
    void quotedAndUnquotedFormsAreTheSameKey() {
        assertDuplicate("status", 2, """
                status: DRAFT
                "status": OPEN
                """);
        assertDuplicate("status", 2, """
                'status': DRAFT
                status: OPEN
                """);
    }

    @Test
    void keysThatDifferOnlyInCaseAreDistinct() {
        assertNoDuplicate("""
                status: DRAFT
                Status: OPEN
                STATUS: CLOSED
                """);
    }

    @Test
    void commentsAndBlankLinesAreIgnored() {
        assertNoDuplicate("""
                # status: DRAFT
                status: OPEN

                  # status: CLOSED
                """);
    }

    @Test
    void emptyInputHasNoDuplicate() {
        assertNoDuplicate("");
        assertEquals(Optional.empty(), DuplicateKeyScanner.findDuplicate(List.of()));
    }

    @Test
    void malformedLinesDoNotThrow() {
        assertNoDuplicate("""
                : nothing
                key without colon
                [unclosed
                {flow: map
                    - - -
                key: value
                """);
    }

    @Test
    void textInsideABlockScalarIsNotAKey() {
        assertNoDuplicate("""
                description: |
                  status: this is prose
                  status: still prose
                status: OPEN
                """);
    }

    @Test
    void scanningResumesAfterABlockScalar() {
        assertDuplicate("status", 5, """
                status: DRAFT
                description: >-
                  folded
                  text
                status: OPEN
                """);
    }

    @Test
    void flowStyleMappingsAreNotInspected() {
        // Documented limitation: only block style is scanned.
        assertNoDuplicate("""
                rewards: { money: 1, money: 2 }
                """);
    }

    @Test
    void theReportNamesTheKeyAndOneBasedLine() {
        Optional<String> found = scan("a: 1\nb: 2\na: 3\n");
        assertTrue(found.isPresent());
        assertTrue(found.get().contains("\"a\"") && found.get().contains("line 3"), found.get());
    }

    @Test
    void repeatAfterABlockScalarInsideAListItemIsFound() {
        assertDuplicate("type", 5, """
                questions:
                  - text: |
                      hello
                    type: SINGLE
                    type: TEXT
                """);
    }
}
