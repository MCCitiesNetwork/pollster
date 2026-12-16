package com.minecraftcitiesnetwork.pollster.backend;

import com.minecraftcitiesnetwork.pollster.api.report.ReportData;
import com.minecraftcitiesnetwork.pollster.api.result.OpenResult;
import com.minecraftcitiesnetwork.pollster.api.result.SubmitResult;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the database layer must guarantee when callers misbehave, race, or share keys across surveys. */
class BackendIntegrityTest extends AbstractDatabaseTest {

    private static final String OTHER_HASH = "b".repeat(64);

    private static List<AnswerRowInput> vote(String option) {
        return List.of(new AnswerRowInput("q", option, null));
    }

    private int rows() throws SQLException {
        return count("SELECT COUNT(*) FROM pollster_responses") + count("SELECT COUNT(*) FROM pollster_answers");
    }

    // --- errors are reported as what they are ------------------------------------------------

    @Test
    void aMissingRequiredValueIsAnErrorNotAlreadyResponded() {
        // Only the one-response-per-player key means "already responded"; a NOT NULL failure is a bug.
        this.backend.open("s", HASH, NOW);
        ResponseSubmission broken = new ResponseSubmission("s", HASH, UUID.randomUUID(), null, NOW, vote("a"));
        assertThrows(RuntimeException.class, () -> this.backend.submit(broken));
    }

    @Test
    void openingWithAnIdTooLongForTheColumnFailsInsteadOfStoringItCut() throws SQLException {
        String tooLong = "s".repeat(49);
        assertThrows(RuntimeException.class, () -> this.backend.open(tooLong, HASH, NOW));
        assertEquals(0, count("SELECT COUNT(*) FROM pollster_survey_state"));
    }

    // --- nothing half-written ---------------------------------------------------------------

    @Test
    void refusedSubmitsWriteNothing() throws SQLException {
        UUID player = UUID.randomUUID();
        assertInstanceOf(SubmitResult.SurveyNotOpen.class, this.backend.submit(submission("never", player, vote("a"))));

        this.backend.open("stale", OTHER_HASH, NOW);
        assertInstanceOf(SubmitResult.ContentChanged.class, this.backend.submit(submission("stale", player, vote("a"))));

        this.backend.open("closed", HASH, NOW);
        this.backend.close("closed", NOW);
        assertInstanceOf(SubmitResult.SurveyNotOpen.class, this.backend.submit(submission("closed", player, vote("a"))));

        assertEquals(0, rows());
        assertFalse(this.backend.hasResponded("stale", player));
    }

    @Test
    void aDuplicateSubmitAddsNoRows() throws SQLException {
        this.backend.open("s", HASH, NOW);
        UUID player = UUID.randomUUID();
        this.backend.submit(submission("s", player, vote("a")));
        int before = rows();
        assertInstanceOf(SubmitResult.AlreadyResponded.class, this.backend.submit(submission("s", player, vote("b"))));
        assertEquals(before, rows());
    }

    @Test
    void aSubmitWhoseAnswerCannotBeStoredLeavesNoResponseAndCanBeRetried() throws SQLException {
        this.backend.open("s", HASH, NOW);
        UUID player = UUID.randomUUID();
        List<AnswerRowInput> badSecondRow = List.of(new AnswerRowInput("q", "a", null),
                new AnswerRowInput("k".repeat(49), "a", null));

        assertThrows(RuntimeException.class, () -> this.backend.submit(submission("s", player, badSecondRow)));

        assertEquals(0, rows());
        assertFalse(this.backend.hasResponded("s", player));
        assertInstanceOf(SubmitResult.Saved.class, this.backend.submit(submission("s", player, vote("a"))));
    }

    @Test
    void submittingAfterAStaleHashWasRefusedWorksWithTheCurrentHash() {
        this.backend.open("s", HASH, NOW);
        UUID player = UUID.randomUUID();
        ResponseSubmission stale = new ResponseSubmission("s", OTHER_HASH, player, NOW, NOW, vote("a"));
        assertInstanceOf(SubmitResult.ContentChanged.class, this.backend.submit(stale));
        assertInstanceOf(SubmitResult.Saved.class, this.backend.submit(submission("s", player, vote("a"))));
    }

    // --- racing a delete --------------------------------------------------------------------

    @Test
    void deletingASurveyWhilePlayersSubmitNeverFailsAndLeavesNoOrphans() throws Exception {
        // Submit locks the state row and then inserts a response; delete took the response gap lock
        // first and then the state row. The opposite orders deadlock, and one side got a raw error.
        ExecutorService pool = Executors.newFixedThreadPool(3);
        try {
            for (int round = 0; round < 40; round++) {
                String id = "race-" + round;
                this.backend.open(id, HASH, NOW);
                this.backend.submit(submission(id, UUID.randomUUID(), vote("a")));
                CyclicBarrier barrier = new CyclicBarrier(3);
                List<Future<?>> tasks = new ArrayList<>();
                tasks.add(pool.submit(() -> {
                    barrier.await();
                    return this.backend.submit(submission(id, UUID.randomUUID(), vote("a")));
                }));
                tasks.add(pool.submit(() -> {
                    barrier.await();
                    return this.backend.submit(submission(id, UUID.randomUUID(), vote("b")));
                }));
                tasks.add(pool.submit(() -> {
                    barrier.await();
                    this.backend.deleteSurveyData(id);
                    return null;
                }));
                for (Future<?> task : tasks) {
                    task.get(30, TimeUnit.SECONDS);
                }
                if (this.backend.state(id).isEmpty()) {
                    assertEquals(0, count("SELECT COUNT(*) FROM pollster_responses WHERE survey_id = '" + id + "'"),
                            "responses survived the delete of " + id);
                }
            }
        } finally {
            pool.shutdownNow();
        }
    }

    // --- surveys do not leak into each other ------------------------------------------------

    @Test
    void reportsCountsAndDeletesAreLimitedToTheirOwnSurvey() {
        this.backend.open("one", HASH, NOW);
        this.backend.open("two", HASH, NOW);
        UUID player = UUID.randomUUID();
        List<AnswerRowInput> sameKeys = List.of(new AnswerRowInput("q", "a", null),
                new AnswerRowInput("why", null, "because"));
        this.backend.submit(submission("one", player, sameKeys));
        this.backend.submit(submission("two", player, sameKeys));
        this.backend.submit(submission("two", UUID.randomUUID(), sameKeys));

        ReportData one = this.backend.reportData("one");
        assertEquals(1, one.participants());
        assertEquals(Map.of("a", 1), one.tallies().get("q").optionVotes());
        assertEquals(1, one.tallies().get("why").texts().size());
        assertEquals(Map.of("one", 1, "two", 2), this.backend.responseCounts());
        assertEquals(Set.of("one", "two"), this.backend.completedSurveys(player));

        this.backend.deleteSurveyData("one");

        assertTrue(this.backend.state("one").isEmpty());
        assertTrue(this.backend.state("two").isPresent());
        assertEquals(Map.of("two", 2), this.backend.responseCounts());
        assertEquals(2, this.backend.reportData("two").participants());
        assertFalse(this.backend.hasResponded("one", player));
        assertTrue(this.backend.hasResponded("two", player));
    }

    // --- stored formats ---------------------------------------------------------------------

    @Test
    void aPlayerIsStoredMostSignificantBytesFirst() throws SQLException {
        // Other tools read this column; the byte order is part of the schema, not an internal detail.
        UUID player = UUID.fromString("00112233-4455-6677-8899-aabbccddeeff");
        this.backend.open("s", HASH, NOW);
        this.backend.submit(submission("s", player, List.of(new AnswerRowInput("why", null, "x"))));
        assertEquals("00112233445566778899AABBCCDDEEFF", string("SELECT HEX(player_uuid) FROM pollster_responses"));
        assertEquals(player, this.backend.reportData("s").tallies().get("why").texts().get(0).player());
    }

    @Test
    void textIsStoredExactlyIncludingEmojiQuotesAndWildcards() {
        String text = "😀 it's \"fine\" \\ 100% _done_ ‮ end";
        this.backend.open("s", HASH, NOW);
        this.backend.submit(submission("s", UUID.randomUUID(), List.of(new AnswerRowInput("why", null, text))));
        assertEquals(text, this.backend.reportData("s").tallies().get("why").texts().get(0).text());
    }

    @Test
    void sameKeyAndOptionInOneSubmissionAreBothStored() {
        // The backend trusts its caller to have deduplicated; pinned so a change here is deliberate.
        this.backend.open("s", HASH, NOW);
        this.backend.submit(submission("s", UUID.randomUUID(),
                List.of(new AnswerRowInput("q", "a", null), new AnswerRowInput("q", "a", null))));
        assertEquals(Map.of("a", 2), this.backend.reportData("s").tallies().get("q").optionVotes());
    }

    // --- survey state transitions -----------------------------------------------------------

    @Test
    void openingAgainKeepsTheFirstHashAndTime() {
        this.backend.open("s", HASH, NOW);
        assertInstanceOf(OpenResult.AlreadyOpened.class, this.backend.open("s", OTHER_HASH, NOW.plusSeconds(60)));
        SurveyStateRecord state = this.backend.state("s").orElseThrow();
        assertEquals(HASH, state.contentHash());
        assertEquals(NOW, state.openedAt());
    }

    @Test
    void closingTwiceKeepsTheFirstCloseTime() {
        this.backend.open("s", HASH, NOW);
        this.backend.close("s", NOW.plusSeconds(10));
        this.backend.close("s", NOW.plusSeconds(20));
        assertEquals(NOW.plusSeconds(10), this.backend.state("s").orElseThrow().closedAt());
    }

    @Test
    void openingAClosedSurveyDoesNotReopenIt() {
        this.backend.open("s", HASH, NOW);
        this.backend.close("s", NOW);
        assertInstanceOf(OpenResult.AlreadyOpened.class, this.backend.open("s", HASH, NOW));
        assertNotNull(this.backend.state("s").orElseThrow().closedAt());
    }

    @Test
    void closingOrReopeningAnUnknownSurveyCreatesNothing() {
        this.backend.close("ghost", NOW);
        this.backend.reopen("ghost");
        assertTrue(this.backend.state("ghost").isEmpty());
    }

    @Test
    void aSurveyCanBeOpenedAfreshAfterItsDataWasDeleted() {
        this.backend.open("s", HASH, NOW);
        this.backend.deleteSurveyData("s");
        assertInstanceOf(OpenResult.Opened.class, this.backend.open("s", OTHER_HASH, NOW));
        assertEquals(OTHER_HASH, this.backend.state("s").orElseThrow().contentHash());
    }

    @Test
    void aResponseWithNoAnswerRowsCountsAsAParticipantOnly() {
        this.backend.open("s", HASH, NOW);
        this.backend.submit(submission("s", UUID.randomUUID(), List.of()));
        ReportData data = this.backend.reportData("s");
        assertEquals(1, data.participants());
        assertEquals(Map.of(), data.tallies());
    }
}
