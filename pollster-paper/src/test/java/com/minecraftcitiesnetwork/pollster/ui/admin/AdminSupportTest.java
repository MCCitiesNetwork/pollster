package com.minecraftcitiesnetwork.pollster.ui.admin;

import com.minecraftcitiesnetwork.pollster.SurveyInvalidException;
import com.minecraftcitiesnetwork.pollster.api.validation.ValidationProblem;
import com.minecraftcitiesnetwork.pollster.api.validation.ValidationProblem.Code;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletionException;

import static com.minecraftcitiesnetwork.pollster.ui.admin.AdminFixture.plain;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdminSupportTest {

    @TempDir
    Path dir;

    // A problem's message may itself contain "; ", so problems travel as a list, never as joined text.
    private static final SurveyInvalidException INVALID = new SurveyInvalidException(List.of(
            new ValidationProblem("if", Code.QUESTION_KEY_RESERVED),
            new ValidationProblem(null, Code.NAME_REQUIRED)));

    @Test
    void aFailureShowsEachProblemWhole_inTheConfiguredFormat() {
        AdminFixture f = new AdminFixture(this.dir);

        List<String> lines = AdminSupport.failure(f.ui, new CompletionException(INVALID), c -> { }).body().stream()
                .map(AdminFixture::plain).toList();

        assertEquals(List.of("Could not save.", "• Question \"if\": This key is a condition keyword; pick another.",
                "• Survey name is required."), lines);
    }

    @Test
    void aReasonAboveAnInputShowsEachProblemWholeOnItsOwnLine() {
        AdminFixture f = new AdminFixture(this.dir);

        String reason = plain(AdminSupport.reason(f.ui, INVALID));

        assertEquals("Question \"if\": This key is a condition keyword; pick another.\nSurvey name is required.", reason);
    }

    @Test
    void anyOtherFailureIsOneLine() {
        AdminFixture f = new AdminFixture(this.dir);

        String shown = plain(AdminSupport.failure(f.ui, new IllegalStateException("Disk full; try later."), c -> { }));

        assertTrue(shown.endsWith("\n• Disk full; try later."), shown);
    }
}
