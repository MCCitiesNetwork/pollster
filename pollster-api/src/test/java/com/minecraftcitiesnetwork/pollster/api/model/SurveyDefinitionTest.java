package com.minecraftcitiesnetwork.pollster.api.model;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

class SurveyDefinitionTest {

    private static Question text(String key) {
        return new Question(key, QuestionType.TEXT, "Why?", List.of(), false, 0, 0, null);
    }

    @Test
    void eachWitherChangesOnlyItsOwnField() {
        SurveyDefinition s = new SurveyDefinition("poll", "Poll", "About", SurveyStatus.DRAFT, false, false, false,
                List.of(), List.of(text("first")));

        Assertions.assertEquals(new SurveyDefinition("poll", "New", "About", SurveyStatus.DRAFT, false, false, false,
                List.of(), List.of(text("first"))), s.withName("New"));
        Assertions.assertEquals(new SurveyDefinition("poll", "Poll", "Other", SurveyStatus.DRAFT, false, false, false,
                List.of(), List.of(text("first"))), s.withDescription("Other"));
        Assertions.assertEquals(new SurveyDefinition("poll", "Poll", "About", SurveyStatus.DRAFT, true, false, false,
                List.of(), List.of(text("first"))), s.withAnonymous(true));
        Assertions.assertEquals(new SurveyDefinition("poll", "Poll", "About", SurveyStatus.DRAFT, false, true, false,
                List.of(), List.of(text("first"))), s.withFeatured(true));
        Assertions.assertEquals(new SurveyDefinition("poll", "Poll", "About", SurveyStatus.DRAFT, false, false, true,
                List.of(), List.of(text("first"))), s.withRequiresPermission(true));
        Assertions.assertEquals(new SurveyDefinition("copy", "Poll", "About", SurveyStatus.DRAFT, false, false, false,
                List.of(), List.of(text("first"))), s.withId("copy"));
    }

    @Test
    void indexOfIsAQuestionsPositionOrMinusOneWhenAbsent() {
        SurveyDefinition survey = new SurveyDefinition("poll", "Poll", "", SurveyStatus.DRAFT, false, false, false,
                List.of(), List.of(text("first"), text("second")));

        Assertions.assertEquals(0, survey.indexOf("first"));
        Assertions.assertEquals(1, survey.indexOf("second"));
        Assertions.assertEquals(-1, survey.indexOf("third"));
    }
}
