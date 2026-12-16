package com.minecraftcitiesnetwork.pollster.api.model;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;

class QuestionTypeTest {

    @Test
    void onlySingleAndMultipleTakeOptions() {
        // TEXT has none and YES_NO's are fixed, so only these two list options of their own.
        EnumSet<QuestionType> taking = EnumSet.noneOf(QuestionType.class);
        for (QuestionType type : QuestionType.values()) {
            if (type.takesOptions()) {
                taking.add(type);
            }
        }
        Assertions.assertEquals(EnumSet.of(QuestionType.SINGLE, QuestionType.MULTIPLE), taking);
    }
}
