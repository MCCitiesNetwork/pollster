package com.minecraftcitiesnetwork.pollster;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.minecraftcitiesnetwork.pollster.SurveyService.SurveyLock;
import com.minecraftcitiesnetwork.pollster.api.flow.Answer;
import com.minecraftcitiesnetwork.pollster.api.flow.SurveyFlow;
import com.minecraftcitiesnetwork.pollster.api.hash.ContentHash;
import com.minecraftcitiesnetwork.pollster.api.model.Option;
import com.minecraftcitiesnetwork.pollster.api.model.Question;
import com.minecraftcitiesnetwork.pollster.api.model.QuestionType;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyStatus;
import com.minecraftcitiesnetwork.pollster.api.report.QuestionTally;
import com.minecraftcitiesnetwork.pollster.api.report.ReportData;
import com.minecraftcitiesnetwork.pollster.api.report.SurveyReport;
import com.minecraftcitiesnetwork.pollster.api.report.TextAnswer;
import com.minecraftcitiesnetwork.pollster.api.result.OpenResult;
import com.minecraftcitiesnetwork.pollster.api.result.SubmitResult;
import com.minecraftcitiesnetwork.pollster.api.validation.ValidationProblem;
import com.minecraftcitiesnetwork.pollster.backend.PollsterBackend;
import com.minecraftcitiesnetwork.pollster.backend.ResponseSubmission;
import com.minecraftcitiesnetwork.pollster.backend.SurveyStateRecord;
import com.minecraftcitiesnetwork.pollster.names.PlayerNames;
import com.minecraftcitiesnetwork.pollster.store.SurveyStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.function.Supplier;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.IntStream;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

class SurveyServiceTest {

    /** Runs every task on the calling thread so tests need no waiting. */
    private static final class DirectExecutorService extends AbstractExecutorService {
        @Override public void shutdown() { }
        @Override public List<Runnable> shutdownNow() { return List.of(); }
        @Override public boolean isShutdown() { return false; }
        @Override public boolean isTerminated() { return false; }
        @Override public boolean awaitTermination(long timeout, TimeUnit unit) { return true; }
        @Override public void execute(Runnable command) { command.run(); }
    }

    /** Holds database work until the test runs it, to interleave a write with another. */
    private static final class QueuedExecutorService extends AbstractExecutorService {
        final ArrayDeque<Runnable> queue = new ArrayDeque<>();
        @Override public void shutdown() { }
        @Override public List<Runnable> shutdownNow() { return List.of(); }
        @Override public boolean isShutdown() { return false; }
        @Override public boolean isTerminated() { return false; }
        @Override public boolean awaitTermination(long timeout, TimeUnit unit) { return true; }
        @Override public void execute(Runnable command) { this.queue.add(command); }
        void runAll() {
            while (!this.queue.isEmpty()) {
                this.queue.poll().run();
            }
        }
    }

    @TempDir
    Path dir;

    /** Answers from a fixed map, or fails every lookup; records each request. */
    private static final class FakePlayerNames implements PlayerNames {
        final Map<UUID, String> known = new HashMap<>();
        final List<Collection<UUID>> requests = new ArrayList<>();
        boolean failing;

        @Override
        public CompletableFuture<Map<UUID, Optional<String>>> namesOf(Collection<UUID> ids) {
            this.requests.add(List.copyOf(ids));
            if (this.failing) {
                return CompletableFuture.failedFuture(new IllegalStateException("lookup down"));
            }
            Map<UUID, Optional<String>> result = new HashMap<>();
            for (UUID id : ids) {
                result.put(id, Optional.ofNullable(this.known.get(id)));
            }
            return CompletableFuture.completedFuture(result);
        }
    }

    private final PollsterBackend backend = mock(PollsterBackend.class);
    /** The state rows the database holds, as {@code backend.states()} returns them. */
    private final Map<String, SurveyStateRecord> stateRows = new HashMap<>();
    private final FakePlayerNames names = new FakePlayerNames();
    /** Survey ids whose player sessions the service ended. */
    private final List<String> ended = new ArrayList<>();
    private final CapturingLog log = new CapturingLog();
    private SurveyStore store;
    private DefaultSurveyService service;

    @BeforeEach
    void setUp() {
        Logger log = Logger.getAnonymousLogger();
        when(this.backend.states()).thenAnswer(call -> Map.copyOf(this.stateRows));
        this.store = new SurveyStore(this.dir, log);
        ExecutorService direct = new DirectExecutorService();
        this.service = serviceOver(this.store, new ExecutorState(Runnable::run, direct, direct));
    }

    /** A service over {@code store} and {@code exec}, with this test's backend, names and ended-session list. */
    private DefaultSurveyService serviceOver(SurveyStore store, ExecutorState exec) {
        return new DefaultSurveyService(store, this.backend, this.names, exec, this.ended::add, this.log.logger);
    }

    private static SurveyDefinition survey(String id, SurveyStatus status) {
        return new SurveyDefinition(id, "Name", "Desc", status, false, false, false, List.of(),
                List.of(new Question("pick", QuestionType.SINGLE, "Pick", List.of(new Option("a", "A"),
                        new Option("b", "B")), true, 0, 0, null)));
    }

    private SurveyDefinition saved(String id, SurveyStatus status) throws Exception {
        SurveyDefinition survey = survey(id, status);
        this.store.save(survey);
        return survey;
    }

    @Test
    void hasCompleted_asksTheDatabaseAboutThatSurveyAndPlayerOnly() {
        UUID player = UUID.randomUUID();
        when(this.backend.hasResponded("poll-a", player)).thenReturn(true);

        assertTrue(this.service.hasCompleted("poll-a", player).join());
        verify(this.backend, never()).completedSurveys(any());
    }

    @Test
    void responseCount_countsThatSurveyOnly() {
        when(this.backend.responseCount("poll-a")).thenReturn(3);

        assertEquals(3, this.service.responseCount("poll-a").join());
        verify(this.backend, never()).responseCounts();
    }

    @Test
    void refreshLocks_detectsHandEdit() throws Exception {
        SurveyDefinition survey = saved("poll-one", SurveyStatus.OPEN);
        this.stateRows.put("poll-one",
                new SurveyStateRecord("poll-one", "stale-hash", Instant.now(), null));
        this.service.refreshLocks().join();
        assertEquals(SurveyLock.CONTENT_CHANGED, this.service.lock("poll-one"));

        this.stateRows.put("poll-one",
                new SurveyStateRecord("poll-one", ContentHash.of(survey), Instant.now(), null));
        this.service.refreshLocks().join();
        assertEquals(SurveyLock.OK, this.service.lock("poll-one"));
    }

    @Test
    void refreshLocks_draftIsNotOpened() throws Exception {
        saved("draft-one", SurveyStatus.DRAFT);
        this.service.refreshLocks().join();
        assertEquals(SurveyLock.NOT_OPENED, this.service.lock("draft-one"));
    }

    @Test
    void submit_refusesWhenLocked() throws Exception {
        SurveyDefinition survey = saved("poll-one", SurveyStatus.OPEN);
        this.stateRows.put("poll-one",
                new SurveyStateRecord("poll-one", "stale-hash", Instant.now(), null));
        this.service.refreshLocks().join();
        SurveyFlow flow = new SurveyFlow(survey, node -> false, Instant.now());
        SubmitResult result = this.service.submit(flow, UUID.randomUUID()).join();
        assertInstanceOf(SubmitResult.ContentChanged.class, result);
        verify(this.backend, never()).submit(any());
    }

    @Test
    void submit_passesThroughWhenLockOk() throws Exception {
        SurveyDefinition survey = saved("poll-one", SurveyStatus.OPEN);
        this.stateRows.put("poll-one",
                new SurveyStateRecord("poll-one", ContentHash.of(survey), Instant.now(), null));
        when(this.backend.submit(any())).thenReturn(new SubmitResult.Saved(7));
        this.service.refreshLocks().join();
        SurveyFlow flow = new SurveyFlow(survey, node -> false, Instant.now());
        flow.answer(new Answer.Choice("a"));
        UUID player = UUID.randomUUID();
        SubmitResult result = this.service.submit(flow, player).join();
        assertEquals(new SubmitResult.Saved(7), result);
        ArgumentCaptor<ResponseSubmission> captor = ArgumentCaptor.forClass(ResponseSubmission.class);
        verify(this.backend).submit(captor.capture());
        assertEquals(ContentHash.of(survey), captor.getValue().contentHash());
        assertEquals(player, captor.getValue().player());
    }

    @Test
    void submit_refusesAFlowThatHasNotReachedTheReview() throws Exception {
        // A replayed Submit button, or any caller, must not save a response with a shown question unanswered.
        SurveyDefinition survey = saved("poll-one", SurveyStatus.OPEN);
        this.stateRows.put("poll-one",
                new SurveyStateRecord("poll-one", ContentHash.of(survey), Instant.now(), null));
        this.service.refreshLocks().join();
        SurveyFlow unanswered = new SurveyFlow(survey, node -> false, Instant.now());

        CompletableFuture<SubmitResult> result = this.service.submit(unanswered, UUID.randomUUID());

        assertTrue(result.isCompletedExceptionally());
        verify(this.backend, never()).submit(any());
    }

    @Test
    void open_writesStatusAndHash() throws Exception {
        SurveyDefinition draft = saved("poll-one", SurveyStatus.DRAFT);
        when(this.backend.open(eq("poll-one"), eq(ContentHash.of(draft)), any(Instant.class)))
                .thenReturn(new OpenResult.Opened());
        OpenResult result = this.service.open("poll-one").join();
        assertInstanceOf(OpenResult.Opened.class, result);
        assertEquals(SurveyStatus.OPEN, this.store.get("poll-one").orElseThrow().status());
        verify(this.backend).open(eq("poll-one"), eq(ContentHash.of(draft)), any(Instant.class));
    }

    @Test
    void open_rejectsInvalidSurvey() throws Exception {
        // The store validates on load and save, so an invalid survey can only reach the service
        // through a store that does not; a mock stands in for that to prove open() checks again.
        SurveyDefinition invalid = new SurveyDefinition("poll-bad", "Name", "Desc", SurveyStatus.DRAFT,
                false, false, false, List.of(), List.of(
                new Question("pick", QuestionType.SINGLE, "Pick", List.of(), true, 0, 0, null)));
        SurveyStore mockStore = mock(SurveyStore.class);
        when(mockStore.get("poll-bad")).thenReturn(Optional.of(invalid));
        ExecutorService direct = new DirectExecutorService();
        DefaultSurveyService strict = serviceOver(mockStore, new ExecutorState(Runnable::run, direct, direct));
        CompletionException ex = assertThrows(CompletionException.class, () -> strict.open("poll-bad").join());
        assertInstanceOf(IllegalStateException.class, ex.getCause());
        assertFalse(ex.getCause().getMessage().isBlank());
        verify(this.backend, never()).open(any(), any(), any());
    }

    @Test
    void duplicate_createsDraftWithNewId() throws Exception {
        saved("poll-one", SurveyStatus.OPEN);
        SurveyDefinition copy = this.service.duplicate("poll-one", "poll-two").join();
        assertEquals("poll-two", copy.id());
        assertEquals(SurveyStatus.DRAFT, copy.status());
        assertTrue(this.store.exists("poll-two"));
        assertEquals(SurveyStatus.OPEN, this.store.get("poll-one").orElseThrow().status());
        assertTrue(this.service.cachedState("poll-two").isEmpty());
        verify(this.backend, never()).open(any(), any(), any());
    }

    @Test
    void duplicate_rejectsTakenId() throws Exception {
        saved("poll-one", SurveyStatus.OPEN);
        saved("poll-two", SurveyStatus.DRAFT);
        CompletionException ex = assertThrows(CompletionException.class,
                () -> this.service.duplicate("poll-one", "poll-two").join());
        assertTaken("poll-two", ex.getCause());
    }

    @Test
    void aSurveyThatIsGone_failsAsMissingEverywhere() {
        for (Supplier<CompletableFuture<?>> call : List.<Supplier<CompletableFuture<?>>>of(
                () -> this.service.open("gone"), () -> this.service.close("gone"), () -> this.service.reopen("gone"),
                () -> this.service.duplicate("gone", "gone-copy"), () -> this.service.report("gone"))) {
            CompletionException ex = assertThrows(CompletionException.class, () -> call.get().join());
            SurveyLifecycleException missing = assertInstanceOf(SurveyLifecycleException.class, ex.getCause());
            assertEquals(SurveyLifecycleException.Reason.MISSING, missing.reason());
        }
    }

    @Test
    void duplicate_refusesAnInvalidIdAsCreateDoes() throws Exception {
        saved("poll-one", SurveyStatus.OPEN);
        CompletionException ex = assertThrows(CompletionException.class,
                () -> this.service.duplicate("poll-one", "Not A Slug").join());
        assertInstanceOf(SurveyInvalidException.class, ex.getCause());
        assertFalse(this.store.exists("Not A Slug"));
    }

    // ---- lifecycle enforcement ---------------------------------------------------------------

    private static SurveyDefinition with(SurveyDefinition s, boolean anonymous, boolean featured) {
        return s.withAnonymous(anonymous).withFeatured(featured);
    }

    private static SurveyDefinition otherQuestions(SurveyDefinition s) {
        return s.withQuestions(List.of(new Question("pick", QuestionType.SINGLE, "Pick again",
                List.of(new Option("a", "A"), new Option("b", "B")), true, 0, 0, null)));
    }

    private static Throwable failure(Runnable call) {
        CompletionException ex = assertThrows(CompletionException.class, call::run);
        return ex.getCause();
    }

    @Test
    void save_anInvalidSurveyFailsWithItsProblemsAsAList() throws Exception {
        SurveyDefinition draft = saved("poll-one", SurveyStatus.DRAFT);

        Throwable cause = failure(() -> this.service.save(draft.withName("")).join());

        SurveyInvalidException invalid = assertInstanceOf(SurveyInvalidException.class, cause);
        assertFalse(invalid.problems().isEmpty());
        assertEquals(ValidationProblem.describe(invalid.problems()), invalid.getMessage());
        assertEquals(draft, this.store.get("poll-one").orElseThrow());
    }

    @Test
    void save_rejectsStatusChange() throws Exception {
        SurveyDefinition draft = saved("poll-one", SurveyStatus.DRAFT);
        Throwable cause = failure(() -> this.service.save(draft.withStatus(SurveyStatus.OPEN)).join());
        assertInstanceOf(IllegalStateException.class, cause);
        assertTrue(cause.getMessage().contains("open, close and reopen"), cause.getMessage());
        assertEquals(SurveyStatus.DRAFT, this.store.get("poll-one").orElseThrow().status());
    }

    @Test
    void create_newSurveyMustBeDraft() {
        Throwable cause = failure(() -> this.service.create(survey("poll-new", SurveyStatus.OPEN)).join());
        assertInstanceOf(IllegalStateException.class, cause);
        assertFalse(this.store.exists("poll-new"));
        this.service.create(survey("poll-new", SurveyStatus.DRAFT)).join();
        assertTrue(this.store.exists("poll-new"));
    }

    @Test
    void create_rejectsTakenId() throws Exception {
        SurveyDefinition existing = saved("poll-one", SurveyStatus.DRAFT);
        assertTaken("poll-one", failure(() -> this.service.create(with(existing, true, true)).join()));
        assertEquals(existing, this.store.get("poll-one").orElseThrow());
    }

    /** A taken id is refused as a survey problem, so editors word it from messages.yml like any other. */
    private static void assertTaken(String id, Throwable failure) {
        SurveyInvalidException invalid = assertInstanceOf(SurveyInvalidException.class, failure);
        assertEquals(List.of(new ValidationProblem(null, ValidationProblem.Code.SURVEY_ID_TAKEN, Map.of("id", id))),
                invalid.problems());
    }

    @Test
    void delete_ofASurveyThatIsAlreadyGone_completesAndLeavesOthersAlone() throws Exception {
        saved("poll-two", SurveyStatus.DRAFT);
        saved("poll-one", SurveyStatus.DRAFT);
        this.service.delete("poll-one").join();

        // A replayed confirm, or two admins deleting at once.
        Assertions.assertDoesNotThrow(() -> this.service.delete("poll-one").join());
        assertTrue(this.store.exists("poll-two"));
    }

    @Test
    void save_cannotRecreateDeletedSurvey() throws Exception {
        SurveyDefinition draft = saved("poll-one", SurveyStatus.DRAFT);
        this.service.delete("poll-one").join();
        // A hub opened before the delete saves a toggle afterwards.
        assertEquals(SurveyLifecycleException.Reason.MISSING,
                reasonOf(() -> this.service.save(with(draft, false, true)).join()));
        assertFalse(this.store.exists("poll-one"));
        assertFalse(Files.exists(this.dir.resolve("poll-one.yml")));
    }

    @Test
    void save_draftAcceptsAnyContentChange() throws Exception {
        SurveyDefinition draft = saved("poll-one", SurveyStatus.DRAFT);
        this.service.save(with(otherQuestions(draft), true, true)).join();
        assertEquals("Pick again", this.store.get("poll-one").orElseThrow().questions().get(0).text());
    }

    @Test
    void save_openRejectsContentAndAnonymousChanges() throws Exception {
        SurveyDefinition open = saved("poll-one", SurveyStatus.OPEN);
        assertInstanceOf(IllegalStateException.class,
                failure(() -> this.service.save(otherQuestions(open)).join()));
        assertInstanceOf(IllegalStateException.class,
                failure(() -> this.service.save(with(open, true, false)).join()));
        assertEquals(open, this.store.get("poll-one").orElseThrow());
        // Featured is not content, so it may still change while the survey is open.
        this.service.save(with(open, false, true)).join();
        assertTrue(this.store.get("poll-one").orElseThrow().featured());
    }

    @Test
    void save_closedRejectsAnyChange() throws Exception {
        SurveyDefinition closed = saved("poll-one", SurveyStatus.CLOSED);
        Throwable cause = failure(() -> this.service.save(with(closed, false, true)).join());
        assertInstanceOf(IllegalStateException.class, cause);
        assertTrue(cause.getMessage().contains("closed"), cause.getMessage());
        assertEquals(closed, this.store.get("poll-one").orElseThrow());
        this.service.save(closed).join();
    }

    @Test
    void save_staleOpenSnapshotCannotUndoClose() throws Exception {
        SurveyDefinition open = saved("poll-one", SurveyStatus.OPEN);
        this.service.close("poll-one").join();
        // An editor that read the survey before the close toggles Featured afterwards.
        assertInstanceOf(IllegalStateException.class,
                failure(() -> this.service.save(with(open, false, true)).join()));
        assertEquals(SurveyStatus.CLOSED, this.store.get("poll-one").orElseThrow().status());
    }

    @Test
    void close_writesCurrentDefinitionNotSnapshot() throws Exception {
        QueuedExecutorService queued = new QueuedExecutorService();
        DefaultSurveyService deferred = serviceOver(this.store, new ExecutorState(Runnable::run, queued, queued));
        SurveyDefinition open = saved("poll-one", SurveyStatus.OPEN);
        var closing = deferred.close("poll-one");
        // A Featured toggle lands between the close being asked for and its write.
        this.store.save(with(open, false, true));
        queued.runAll();
        closing.join();
        SurveyDefinition result = this.store.get("poll-one").orElseThrow();
        assertEquals(SurveyStatus.CLOSED, result.status());
        assertTrue(result.featured(), "the close must not write back the pre-toggle snapshot");
    }

    @Test
    void open_requiresDraft() throws Exception {
        saved("poll-one", SurveyStatus.CLOSED);
        assertInstanceOf(IllegalStateException.class, failure(() -> this.service.open("poll-one").join()));
        verify(this.backend, never()).open(any(), any(), any());
        assertEquals(SurveyStatus.CLOSED, this.store.get("poll-one").orElseThrow().status());
    }

    @Test
    void closeAndDelete_endTheSurveysSessions_openAndReopenDoNot() throws Exception {
        // No player may stay in a survey that is closed or gone, whichever caller closed it.
        saved("poll-one", SurveyStatus.DRAFT);
        this.service.open("poll-one").join();
        this.service.close("poll-one").join();
        this.service.reopen("poll-one").join();
        assertEquals(List.of("poll-one"), this.ended);

        this.service.delete("poll-one").join();
        assertEquals(List.of("poll-one", "poll-one"), this.ended);
    }

    @Test
    void open_refusesASurveyWithNoQuestions() throws Exception {
        // The service owns this rule, not only the editor: any caller that opens gets the same answer.
        this.store.save(survey("poll-one", SurveyStatus.DRAFT).withQuestions(List.of()));

        Throwable cause = failure(() -> this.service.open("poll-one").join());

        assertInstanceOf(IllegalStateException.class, cause);
        assertTrue(cause.getMessage().contains(ValidationProblem.Code.NO_QUESTIONS.english()), cause.getMessage());
        verify(this.backend, never()).open(any(), any(), any());
        assertEquals(SurveyStatus.DRAFT, this.store.get("poll-one").orElseThrow().status());
    }

    @Test
    void close_requiresOpen() throws Exception {
        saved("poll-one", SurveyStatus.DRAFT);
        assertInstanceOf(IllegalStateException.class, failure(() -> this.service.close("poll-one").join()));
        verify(this.backend, never()).close(any(), any());
    }

    @Test
    void reopen_requiresClosed() throws Exception {
        saved("poll-one", SurveyStatus.DRAFT);
        assertInstanceOf(IllegalStateException.class, failure(() -> this.service.reopen("poll-one").join()));
        verify(this.backend, never()).reopen(any());
        assertEquals(SurveyStatus.DRAFT, this.store.get("poll-one").orElseThrow().status());
    }

    // ---- anonymity after a hand edit -------------------------------------------------------

    @Test
    void refreshLocks_draftWithStateRowIsChecked() throws Exception {
        // A file hand-edited back to DRAFT after it was opened still has its state row.
        saved("poll-one", SurveyStatus.DRAFT);
        this.stateRows.put("poll-one",
                new SurveyStateRecord("poll-one", "stale-hash", Instant.now(), null));
        this.service.refreshLocks().join();
        assertEquals(SurveyLock.CONTENT_CHANGED, this.service.lock("poll-one"));
    }

    @Test
    void report_forcesAnonymousWhenLockNotOk() throws Exception {
        // Opened anonymous, then hand-edited to anonymous: false.
        SurveyDefinition named = saved("poll-one", SurveyStatus.OPEN);
        SurveyDefinition promised = with(named, true, false);
        this.stateRows.put("poll-one",
                new SurveyStateRecord("poll-one", ContentHash.of(promised), Instant.now(), null));
        when(this.backend.reportData("poll-one")).thenReturn(
                new ReportData(0, OptionalDouble.empty(),
                        Map.of()));
        this.service.refreshLocks().join();
        assertEquals(SurveyLock.CONTENT_CHANGED, this.service.lock("poll-one"));
        assertTrue(this.service.report("poll-one").join().survey().anonymous());
    }

    @Test
    void report_keepsNamesWhenLockOk() throws Exception {
        SurveyDefinition named = saved("poll-one", SurveyStatus.OPEN);
        this.stateRows.put("poll-one",
                new SurveyStateRecord("poll-one", ContentHash.of(named), Instant.now(), null));
        when(this.backend.reportData("poll-one")).thenReturn(
                new ReportData(0, OptionalDouble.empty(),
                        Map.of()));
        this.service.refreshLocks().join();
        assertFalse(this.service.report("poll-one").join().survey().anonymous());
    }

    // ---- names in reports ------------------------------------------------------------------

    private static final UUID ALEX = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");
    private static final UUID UNKNOWN = UUID.fromString("7c9e6679-7425-40de-944b-e07fc1f90ae7");

    private static SurveyDefinition textSurvey(String id, boolean anonymous) {
        return new SurveyDefinition(id, "Name", "Desc", SurveyStatus.OPEN, anonymous, false, false, List.of(),
                List.of(new Question("why", QuestionType.TEXT, "Why", List.of(), true, 0, 0, null)));
    }

    /** Saves an opened text survey whose lock is OK, with one answer each from ALEX and UNKNOWN. */
    private void openedTextSurvey(boolean anonymous) throws Exception {
        openedTextSurvey(anonymous, List.of(new TextAnswer("trains", ALEX),
                new TextAnswer("parks", UNKNOWN)));
        this.names.known.put(ALEX, "Alex");
    }

    private void openedTextSurvey(boolean anonymous, List<TextAnswer> texts) throws Exception {
        SurveyDefinition survey = textSurvey("poll-one", anonymous);
        this.store.save(survey);
        openedAs(survey, ContentHash.of(survey));
        when(this.backend.reportData("poll-one")).thenReturn(new ReportData(texts.size(),
                OptionalDouble.empty(), Map.of("why", new QuestionTally(texts.size(), 0, Map.of(), Map.of(), texts))));
        this.service.refreshLocks().join();
    }

    /** Twenty answers in submission order, a0 first. */
    private static List<String> submitted() {
        return IntStream.range(0, 20).mapToObj(i -> "a" + i).toList();
    }

    private static List<TextAnswer> answers(List<String> texts) {
        return texts.stream().map(t -> new TextAnswer(t, UUID.randomUUID())).toList();
    }

    private List<String> reportedTexts() {
        return this.service.report("poll-one").join().questions().getFirst().texts().stream()
                .map(TextAnswer::text).toList();
    }

    @Test
    void report_anonymousTextAnswersAreNotInSubmissionOrder() throws Exception {
        // Submission order could be matched against who was online, so every reader of an
        // anonymous report (the dialog pages, the published paste) gets the answers mixed.
        openedTextSurvey(true, answers(submitted()));

        List<String> shown = reportedTexts();

        assertEquals(Set.copyOf(submitted()), Set.copyOf(shown));
        assertEquals(20, shown.size());
        assertNotEquals(submitted(), shown);
    }

    @Test
    void report_anonymousTextAnswersCarryNoAuthor() throws Exception {
        // Every reader of the report (screens, paste, future exports) then gets anonymity for free.
        openedTextSurvey(true, answers(submitted()));

        for (TextAnswer answer : this.service.report("poll-one").join().questions().getFirst().texts()) {
            assertNull(answer.player());
        }
    }

    @Test
    void report_namedTextAnswersKeepSubmissionOrder() throws Exception {
        openedTextSurvey(false, answers(submitted()));

        assertEquals(submitted(), reportedTexts());
    }

    @Test
    void report_resolvesNamesForNamedSurvey() throws Exception {
        openedTextSurvey(false);

        SurveyReport report = this.service.report("poll-one").join();

        assertEquals("Alex", report.playerNames().get(ALEX));
        assertEquals(1, this.names.requests.size());
        assertEquals(Set.of(ALEX, UNKNOWN), Set.copyOf(this.names.requests.getFirst()));
    }

    @Test
    void report_unknownPlayerShowsShortUuid() throws Exception {
        openedTextSurvey(false);

        SurveyReport report = this.service.report("poll-one").join();

        assertEquals("7c9e6679…", report.playerNames().get(UNKNOWN));
    }

    @Test
    void report_anonymousSurveyNeverLooksUpNames() throws Exception {
        openedTextSurvey(true);

        SurveyReport report = this.service.report("poll-one").join();

        assertTrue(report.playerNames().isEmpty());
        assertTrue(this.names.requests.isEmpty());
    }

    @Test
    void report_forcedAnonymousNeverLooksUpNames() throws Exception {
        // Opened anonymous, then hand-edited to anonymous: false; the lock rule hides names.
        SurveyDefinition named = textSurvey("poll-one", false);
        this.store.save(named);
        openedAs(named, ContentHash.of(textSurvey("poll-one", true)));
        when(this.backend.reportData("poll-one")).thenReturn(new ReportData(1, OptionalDouble.empty(),
                Map.of("why", new QuestionTally(1, 0, Map.of(), Map.of(),
                        List.of(new TextAnswer("trains", ALEX))))));
        this.service.refreshLocks().join();

        SurveyReport report = this.service.report("poll-one").join();

        assertTrue(report.survey().anonymous());
        assertTrue(report.playerNames().isEmpty());
        assertTrue(this.names.requests.isEmpty());
    }

    @Test
    void report_nameLookupFailureStillYieldsShortForms() throws Exception {
        openedTextSurvey(false);
        this.names.failing = true;

        SurveyReport report = this.service.report("poll-one").join();

        assertEquals("0f8fad5b…", report.playerNames().get(ALEX));
        assertEquals("7c9e6679…", report.playerNames().get(UNKNOWN));
        assertEquals(1, this.log.atLeast(Level.WARNING).size(), this.log.messages().toString());
    }

    @Test
    void report_completesOnMainThreadAfterNameLookup() throws Exception {
        ExecutorService main = namedMainThread();
        QueuedExecutorService database = new QueuedExecutorService();
        try {
            DefaultSurveyService threaded = serviceOver(this.store, new ExecutorState(main, database, database));
            openedTextSurvey(false);
            threaded.refreshLocksBlocking();
            var reporting = threaded.report("poll-one");
            assertEquals(MAIN, callbackThread(reporting, database));
            assertEquals("Alex", reporting.join().playerNames().get(ALEX));
        } finally {
            main.shutdownNow();
        }
    }

    // ---- visibleTo ---------------------------------------------------------------------------

    private void openedAs(SurveyDefinition survey, String hash) {
        this.stateRows.put(survey.id(),
                new SurveyStateRecord(survey.id(), hash, Instant.now(), null));
    }

    @Test
    void visibleTo_onlyOpenUnlockedAndPermitted() throws Exception {
        SurveyDefinition open = saved("poll-open", SurveyStatus.OPEN);
        openedAs(open, ContentHash.of(open));
        SurveyDefinition closed = saved("poll-closed", SurveyStatus.CLOSED);
        openedAs(closed, ContentHash.of(closed));
        saved("poll-draft", SurveyStatus.DRAFT);
        SurveyDefinition locked = saved("poll-locked", SurveyStatus.OPEN);
        openedAs(locked, "stale-hash");
        SurveyDefinition gated = open.withId("poll-gated").withRequiresPermission(true);
        this.store.save(gated);
        openedAs(gated, ContentHash.of(gated));
        this.service.refreshLocks().join();

        Player without = mock(Player.class);
        when(without.hasPermission("pollster.use")).thenReturn(true);
        assertEquals(List.of("poll-open"), this.service.visibleTo(without).stream().map(SurveyDefinition::id).toList());

        Player with = mock(Player.class);
        when(with.hasPermission("pollster.use")).thenReturn(true);
        when(with.hasPermission("pollster.survey.poll-gated")).thenReturn(true);
        assertEquals(List.of("poll-gated", "poll-open"),
                this.service.visibleTo(with).stream().map(SurveyDefinition::id).toList());
    }
    @Test
    void visibleTo_showsNothingToAPlayerWhoMayNotTakeSurveys() throws Exception {
        // pollster.use is "take surveys": without it, no list entry and no featured prompt on join.
        SurveyDefinition open = saved("poll-open", SurveyStatus.OPEN);
        openedAs(open, ContentHash.of(open));
        this.service.refreshLocks().join();
        Player banned = mock(Player.class);
        when(banned.hasPermission("pollster.survey.poll-open")).thenReturn(true);
        assertEquals(List.of(), this.service.visibleTo(banned));
    }

    // ---- completion thread -------------------------------------------------------------------

    private static final String MAIN = "pollster-test-main";

    /** A real single main thread, so a test can see which thread a callback ran on. */
    private static ExecutorService namedMainThread() {
        return Executors.newSingleThreadExecutor(runnable -> new Thread(runnable, MAIN));
    }

    /** Attaches the callback before the queued database work runs, so it cannot run inline. */
    private static String callbackThread(CompletableFuture<?> future,
                                         QueuedExecutorService database) throws Exception {
        CompletableFuture<String> thread = new CompletableFuture<>();
        future.whenComplete((value, error) -> thread.complete(Thread.currentThread().getName()));
        database.runAll();
        return thread.get(5, TimeUnit.SECONDS);
    }

    @Test
    void save_failureCompletesOnMainThread() throws Exception {
        ExecutorService main = namedMainThread();
        QueuedExecutorService database = new QueuedExecutorService();
        try {
            DefaultSurveyService threaded = serviceOver(this.store, new ExecutorState(main, database, database));
            SurveyDefinition closed = saved("poll-one", SurveyStatus.CLOSED);
            var saving = threaded.save(with(closed, false, true));
            assertEquals(MAIN, callbackThread(saving, database));
            CompletionException ex = assertThrows(CompletionException.class, saving::join);
            assertInstanceOf(IllegalStateException.class, ex.getCause());
        } finally {
            main.shutdownNow();
        }
    }

    @Test
    void refreshLocks_failureCompletesOnMainThread() throws Exception {
        ExecutorService main = namedMainThread();
        QueuedExecutorService database = new QueuedExecutorService();
        try {
            DefaultSurveyService threaded = serviceOver(this.store, new ExecutorState(main, database, database));
            saved("poll-one", SurveyStatus.OPEN);
            when(this.backend.states()).thenThrow(new IllegalStateException("database down"));
            var refreshing = threaded.refreshLocks();
            assertEquals(MAIN, callbackThread(refreshing, database));
            CompletionException ex = assertThrows(CompletionException.class, refreshing::join);
            assertInstanceOf(IllegalStateException.class, ex.getCause());
        } finally {
            main.shutdownNow();
        }
    }

    // ---- lifecycle rejections carry a reason the dialogs can translate ------------------------

    private static SurveyLifecycleException.Reason reasonOf(Runnable call) {
        Throwable cause = failure(call);
        assertInstanceOf(SurveyLifecycleException.class, cause);
        return ((SurveyLifecycleException) cause).reason();
    }

    @Test
    void lifecycle_rejectionsCarryReasons() throws Exception {
        SurveyDefinition closed = saved("poll-closed", SurveyStatus.CLOSED);
        assertEquals(SurveyLifecycleException.Reason.CLOSED,
                reasonOf(() -> this.service.save(with(closed, false, true)).join()));
        SurveyDefinition open = saved("poll-open", SurveyStatus.OPEN);
        assertEquals(SurveyLifecycleException.Reason.CONTENT_LOCKED,
                reasonOf(() -> this.service.save(otherQuestions(open)).join()));
        assertEquals(SurveyLifecycleException.Reason.STATUS_CHANGED,
                reasonOf(() -> this.service.save(open.withStatus(SurveyStatus.CLOSED)).join()));
        assertEquals(SurveyLifecycleException.Reason.STATUS_CHANGED,
                reasonOf(() -> this.service.reopen("poll-open").join()));
        assertEquals(SurveyLifecycleException.Reason.STATUS_CHANGED,
                reasonOf(() -> this.service.close("poll-closed").join()));
        assertEquals(SurveyLifecycleException.Reason.STATUS_CHANGED,
                reasonOf(() -> this.service.open("poll-open").join()));
    }

    @Test
    void refreshLocks_failureStillChecksReloadedFilesAgainstCachedState() throws Exception {
        SurveyDefinition open = saved("poll-one", SurveyStatus.OPEN);
        openedAs(open, ContentHash.of(open));
        this.service.refreshLocks().join();
        assertEquals(SurveyLock.OK, this.service.lock("poll-one"));

        // The file is hand-edited, then the reload's database read fails.
        this.store.save(otherQuestions(open));
        when(this.backend.states()).thenThrow(new IllegalStateException("database down"));
        assertThrows(CompletionException.class, () -> this.service.refreshLocks().join());

        assertEquals(SurveyLock.CONTENT_CHANGED, this.service.lock("poll-one"));
    }
}
