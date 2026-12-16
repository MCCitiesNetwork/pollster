package com.minecraftcitiesnetwork.pollster.api.validation;

import com.minecraftcitiesnetwork.pollster.api.validation.ValidationProblem.Code;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

class ValidationProblemTest {

    @Test
    void aProblemNamesItsQuestionWhenItHasOne() {
        Assertions.assertEquals("Question \"why\": Question text is required.",
                new ValidationProblem("why", Code.QUESTION_TEXT_REQUIRED).describe());
        Assertions.assertEquals("Survey name is required.", new ValidationProblem(null, Code.NAME_REQUIRED).describe());
    }

    @Test
    void problemsJoinForOneLogLine() {
        Assertions.assertEquals("Survey name is required.; Question \"why\": Question text is required.",
                ValidationProblem.describe(List.of(new ValidationProblem(null, Code.NAME_REQUIRED),
                        new ValidationProblem("why", Code.QUESTION_TEXT_REQUIRED))));
    }

    @Test
    void theMessageFillsInTheProblemsValues() {
        Assertions.assertEquals("Duplicate option key \"red\".",
                new ValidationProblem("colour", Code.OPTION_KEY_DUPLICATE, Map.of("option", "red")).message());
    }

    @Test
    void aValueThatLooksLikeAPlaceholderIsInsertedAsWritten() {
        // Staff write option keys and conditions, so a value is never read as another placeholder.
        Assertions.assertEquals("show-if compares \"<option>\" with \"x\", which is not one of its options.",
                new ValidationProblem("q", Code.SHOW_IF_UNKNOWN_OPTION,
                        Map.of("question", "<option>", "option", "x")).message());
    }

    @Test
    void aProblemMustCarryExactlyTheValuesItsMessageUses() {
        // Caught where the problem is made, so a validator change cannot ship a message with a hole in it.
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> new ValidationProblem("colour", Code.OPTION_KEY_DUPLICATE));
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> new ValidationProblem(null, Code.NAME_REQUIRED, Map.of("name", "x")));
    }
}
