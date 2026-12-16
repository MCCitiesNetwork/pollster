package com.minecraftcitiesnetwork.pollster.api.model;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class SurveyStatusTest {

    @Test
    void aDraftChangesFreely_anOpenSurveyOnlyItsSettings_aClosedOneNothing() {
        Assertions.assertTrue(SurveyStatus.DRAFT.contentEditable());
        Assertions.assertTrue(SurveyStatus.DRAFT.settingsEditable());

        Assertions.assertFalse(SurveyStatus.OPEN.contentEditable());
        Assertions.assertTrue(SurveyStatus.OPEN.settingsEditable());

        Assertions.assertFalse(SurveyStatus.CLOSED.contentEditable());
        Assertions.assertFalse(SurveyStatus.CLOSED.settingsEditable());
    }
}
