package com.minecraftcitiesnetwork.pollster;

import com.minecraftcitiesnetwork.pollster.SurveyLifecycleException.Reason;
import com.minecraftcitiesnetwork.pollster.api.flow.SurveyFlow;
import com.minecraftcitiesnetwork.pollster.api.hash.ContentHash;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyStatus;
import com.minecraftcitiesnetwork.pollster.api.report.ReportBuilder;
import com.minecraftcitiesnetwork.pollster.api.report.SurveyReport;
import com.minecraftcitiesnetwork.pollster.api.report.TextAnswer;
import com.minecraftcitiesnetwork.pollster.api.result.OpenResult;
import com.minecraftcitiesnetwork.pollster.api.result.SubmitResult;
import com.minecraftcitiesnetwork.pollster.api.validation.SurveyValidator;
import com.minecraftcitiesnetwork.pollster.api.validation.ValidationProblem;
import com.minecraftcitiesnetwork.pollster.backend.AnswerRowInput;
import com.minecraftcitiesnetwork.pollster.backend.PollsterBackend;
import com.minecraftcitiesnetwork.pollster.backend.ResponseSubmission;
import com.minecraftcitiesnetwork.pollster.backend.SurveyStateRecord;
import com.minecraftcitiesnetwork.pollster.names.PlayerNames;
import com.minecraftcitiesnetwork.pollster.store.SurveyStore;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Combines survey files with database state. Blocking work runs on the database executor; every
 * returned future completes on the main thread, which is also the only thread that touches the caches.
 */
public final class DefaultSurveyService implements SurveyService {

    private final SurveyStore store;
    private final PollsterBackend backend;
    private final PlayerNames names;
    private final ExecutorState exec;
    private final Consumer<String> endSessions;
    private final Logger log;
    // Replaced wholesale, so a reader never sees a half-updated map.
    private volatile Map<String, SurveyStateRecord> states = Map.of();
    private volatile Map<String, SurveyLock> locks = Map.of();
    private final SecureRandom shuffler = new SecureRandom();
    /**
     * One monitor per survey id. Every file write re-reads the current definition and writes while
     * holding it, so a status change and an editor save can never overwrite each other.
     */
    private final ConcurrentHashMap<String, Object> writeLocks = new ConcurrentHashMap<>();

    /**
     * @param endSessions ends every player session in a survey; called once the survey is closed
     *                    or deleted, so no caller has to remember to
     */
    public DefaultSurveyService(@NotNull SurveyStore store, @NotNull PollsterBackend backend,
                                @NotNull PlayerNames names, @NotNull ExecutorState exec,
                                @NotNull Consumer<String> endSessions, @NotNull Logger log) {
        this.store = store;
        this.backend = backend;
        this.names = names;
        this.exec = exec;
        this.endSessions = endSessions;
        this.log = log;
    }

    // ---- locks and cached state ----------------------------------------------------------

    @Override
    public @NotNull CompletableFuture<Map<String, SurveyLock>> refreshLocks() {
        return this.exec.onDatabase(this::loadStates)
                .handle((loaded, error) -> {
                    if (error != null) {
                        // The database could not be read, but the files may have just been reloaded.
                        // Check them against the cached rows so a hand-edited file is not left marked OK.
                        applyStates(this.states);
                        throw Failures.passedOn(error);
                    }
                    return applyStates(loaded);
                });
    }

    /**
     * Blocking variant for plugin start-up, where the caller is the main thread and cannot wait on a
     * future that needs the main thread to complete.
     */
    public @NotNull Map<String, SurveyLock> refreshLocksBlocking() {
        return applyStates(loadStates());
    }

    private Map<String, SurveyStateRecord> loadStates() {
        Map<String, SurveyStateRecord> rows = this.backend.states();
        Map<String, SurveyStateRecord> loaded = new HashMap<>();
        // Drafts too: a file hand-edited back to DRAFT keeps its state row, and a state row means
        // the survey has been opened, so its lock must still be checked. Rows for surveys with no
        // file are left out.
        for (SurveyDefinition survey : this.store.all()) {
            SurveyStateRecord state = rows.get(survey.id());
            if (state != null) {
                loaded.put(survey.id(), state);
            }
        }
        return loaded;
    }

    private Map<String, SurveyLock> applyStates(Map<String, SurveyStateRecord> loaded) {
        this.states = Map.copyOf(loaded);
        Map<String, SurveyLock> computed = new HashMap<>();
        for (SurveyDefinition survey : this.store.all()) {
            SurveyLock lock = computeLock(survey);
            computed.put(survey.id(), lock);
            if (lock == SurveyLock.CONTENT_CHANGED) {
                this.log.warning("Survey '" + survey.id() + "' was edited after it was opened. "
                        + "It is locked until the edit is reverted or the survey is duplicated.");
            }
        }
        this.locks = Map.copyOf(computed);
        return this.locks;
    }

    private SurveyLock computeLock(SurveyDefinition survey) {
        SurveyStateRecord state = this.states.get(survey.id());
        if (state == null) {
            return SurveyLock.NOT_OPENED;
        }
        return state.contentHash().equals(ContentHash.of(survey)) ? SurveyLock.OK : SurveyLock.CONTENT_CHANGED;
    }

    /**
     * Records a survey's new state row (or that it has none) and recomputes its lock from it. A
     * survey that is no longer open (closed, or deleted) has its player sessions ended here.
     */
    private void stateChanged(String id, Optional<SurveyStateRecord> state) {
        Map<String, SurveyStateRecord> copy = new HashMap<>(this.states);
        state.ifPresentOrElse(value -> copy.put(id, value), () -> copy.remove(id));
        this.states = Map.copyOf(copy);
        recomputeLock(id);
        if (this.store.get(id).map(survey -> survey.status() != SurveyStatus.OPEN).orElse(true)) {
            this.endSessions.accept(id);
        }
    }

    private void recomputeLock(String id) {
        Map<String, SurveyLock> copy = new HashMap<>(this.locks);
        this.store.get(id).ifPresentOrElse(survey -> copy.put(id, computeLock(survey)), () -> copy.remove(id));
        this.locks = Map.copyOf(copy);
    }

    @Override
    public @NotNull SurveyLock lock(@NotNull String surveyId) {
        return this.locks.getOrDefault(surveyId, SurveyLock.NOT_OPENED);
    }

    @Override
    public @NotNull Optional<SurveyStateRecord> cachedState(@NotNull String surveyId) {
        return Optional.ofNullable(this.states.get(surveyId));
    }

    // ---- reading -------------------------------------------------------------------------

    @Override
    public @NotNull Optional<SurveyDefinition> survey(@NotNull String surveyId) {
        return this.store.get(surveyId);
    }

    @Override
    public @NotNull List<SurveyDefinition> surveys() {
        return this.store.all();
    }

    @Override
    public @NotNull List<SurveyDefinition> visibleTo(@NotNull Player player) {
        return this.store.all().stream()
                .filter(survey -> SurveyService.takeable(this, player, survey))
                .toList();
    }

    // ---- lifecycle -----------------------------------------------------------------------

    @Override
    public @NotNull CompletableFuture<OpenResult> open(@NotNull String surveyId) {
        Optional<SurveyDefinition> found = this.store.get(surveyId);
        if (found.isEmpty()) {
            return CompletableFuture.failedFuture(noSurvey(surveyId));
        }
        // Checked up front for a quick answer, and again inside the write against the current file.
        try {
            checkOpenable(found.get());
        } catch (IllegalStateException e) {
            return CompletableFuture.failedFuture(e);
        }
        return this.exec.onDatabase(() -> underWriteLock(surveyId, () -> {
            SurveyDefinition current = current(surveyId);
            checkOpenable(current);
            OpenResult result = this.backend.open(surveyId, ContentHash.of(current), Instant.now());
            writeFile(current.withStatus(SurveyStatus.OPEN));
            return new Opening(result, this.backend.state(surveyId));
        })).thenApply(opening -> {
            stateChanged(surveyId, opening.state());
            return opening.result();
        });
    }

    private static void checkOpenable(SurveyDefinition survey) {
        if (survey.status() != SurveyStatus.DRAFT) {
            throw new SurveyLifecycleException(Reason.STATUS_CHANGED, "Survey '" + survey.id() + "' is "
                    + survey.status().name().toLowerCase(Locale.ROOT) + "; only a draft can be opened.");
        }
        List<ValidationProblem> problems = SurveyService.openProblems(survey);
        if (!problems.isEmpty()) {
            throw new IllegalStateException(
                    "Survey '" + survey.id() + "' cannot be opened: " + ValidationProblem.describe(problems));
        }
    }

    private record Opening(OpenResult result, Optional<SurveyStateRecord> state) {
    }

    @Override
    public @NotNull CompletableFuture<Void> close(@NotNull String surveyId) {
        return changeStatus(surveyId, SurveyStatus.OPEN, SurveyStatus.CLOSED,
                () -> this.backend.close(surveyId, Instant.now()));
    }

    @Override
    public @NotNull CompletableFuture<Void> reopen(@NotNull String surveyId) {
        return changeStatus(surveyId, SurveyStatus.CLOSED, SurveyStatus.OPEN, () -> this.backend.reopen(surveyId));
    }

    private CompletableFuture<Void> changeStatus(String surveyId, SurveyStatus from, SurveyStatus to,
                                                 Runnable databaseStep) {
        if (!this.store.exists(surveyId)) {
            return CompletableFuture.failedFuture(noSurvey(surveyId));
        }
        return this.exec.onDatabase(() -> underWriteLock(surveyId, () -> {
            // The definition is read here, not on the main thread before the hop, so an editor
            // save that landed in between is kept rather than overwritten by an older snapshot.
            SurveyDefinition current = current(surveyId);
            if (current.status() != from) {
                throw new SurveyLifecycleException(Reason.STATUS_CHANGED, "Survey '" + surveyId + "' is "
                        + current.status().name().toLowerCase(Locale.ROOT) + ", not "
                        + from.name().toLowerCase(Locale.ROOT) + ".");
            }
            databaseStep.run();
            writeFile(current.withStatus(to));
            return this.backend.state(surveyId);
        })).thenAccept(state -> stateChanged(surveyId, state));
    }

    @Override
    public @NotNull CompletableFuture<Void> save(@NotNull SurveyDefinition survey) {
        List<ValidationProblem> problems = SurveyValidator.validate(survey);
        if (!problems.isEmpty()) {
            return CompletableFuture.failedFuture(new SurveyInvalidException(problems));
        }
        return this.exec.onDatabase(() -> underWriteLock(survey.id(), () -> {
            SurveyDefinition current = current(survey.id());
            checkEditable(current, survey);
            writeFile(survey);
            return (Void) null;
        })).thenAccept(ignored -> recomputeLock(survey.id()));
    }

    @Override
    public @NotNull CompletableFuture<Void> create(@NotNull SurveyDefinition survey) {
        List<ValidationProblem> problems = SurveyValidator.validate(survey);
        if (!problems.isEmpty()) {
            return CompletableFuture.failedFuture(new SurveyInvalidException(problems));
        }
        if (survey.status() != SurveyStatus.DRAFT) {
            return CompletableFuture.failedFuture(new IllegalStateException(
                    "A new survey must start as a draft; status changes only through open, close and reopen."));
        }
        return this.exec.onDatabase(() -> underWriteLock(survey.id(), () -> {
            if (this.store.exists(survey.id())) {
                throw idTaken(survey.id());
            }
            writeFile(survey);
            return (Void) null;
        })).thenAccept(ignored -> recomputeLock(survey.id()));
    }

    /**
     * The content lock, enforced here so no caller can bypass it: status only moves through
     * open, close and reopen; an open survey keeps its content hash (questions and anonymity);
     * a closed survey does not change at all.
     */
    private static void checkEditable(SurveyDefinition current, SurveyDefinition updated) {
        String id = updated.id();
        if (updated.status() != current.status()) {
            throw new SurveyLifecycleException(Reason.STATUS_CHANGED, "Survey '" + id + "' cannot change status by saving; status changes "
                    + "only through open, close and reopen.");
        }
        SurveyStatus status = current.status();
        if (!status.settingsEditable() && !updated.equals(current)) {
            throw new SurveyLifecycleException(Reason.CLOSED, "Survey '" + id + "' is closed and cannot be edited. "
                    + "Reopen or duplicate it first.");
        }
        if (!status.contentEditable() && !ContentHash.of(updated).equals(ContentHash.of(current))) {
            throw new SurveyLifecycleException(Reason.CONTENT_LOCKED, "Survey '" + id + "' is open, so its questions and anonymity "
                    + "cannot change. Duplicate it to make a new version.");
        }
    }

    private static SurveyLifecycleException noSurvey(String id) {
        return new SurveyLifecycleException(Reason.MISSING, "No survey '" + id + "'.");
    }

    private static SurveyInvalidException idTaken(String id) {
        return new SurveyInvalidException(List.of(new ValidationProblem(null, ValidationProblem.Code.SURVEY_ID_TAKEN, Map.of("id", id))));
    }

    private SurveyDefinition current(String surveyId) {
        return this.store.get(surveyId).orElseThrow(() -> noSurvey(surveyId));
    }

    private <T> T underWriteLock(String surveyId, Supplier<T> work) {
        synchronized (this.writeLocks.computeIfAbsent(surveyId, ignored -> new Object())) {
            return work.get();
        }
    }

    private void writeFile(SurveyDefinition survey) {
        try {
            this.store.save(survey);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void deleteFile(String surveyId) {
        try {
            this.store.delete(surveyId);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public @NotNull CompletableFuture<SurveyDefinition> duplicate(@NotNull String sourceId, @NotNull String newId) {
        Optional<SurveyDefinition> source = this.store.get(sourceId);
        if (source.isEmpty()) {
            return CompletableFuture.failedFuture(noSurvey(sourceId));
        }
        SurveyDefinition s = source.get();
        SurveyDefinition copy = s.withId(newId).withStatus(SurveyStatus.DRAFT);
        // A copy is a new draft, so it is refused exactly as create refuses one (bad id, id taken).
        return create(copy).thenApply(ignored -> copy);
    }

    @Override
    public @NotNull CompletableFuture<Void> delete(@NotNull String surveyId) {
        return this.exec.onDatabase(() -> underWriteLock(surveyId, () -> {
            this.backend.deleteSurveyData(surveyId);
            deleteFile(surveyId);
            return (Void) null;
        })).thenAccept(ignored -> stateChanged(surveyId, Optional.empty()));
    }

    // ---- responses -----------------------------------------------------------------------

    @Override
    public @NotNull CompletableFuture<SubmitResult> submit(@NotNull SurveyFlow flow, @NotNull UUID player) {
        SurveyDefinition survey = flow.survey();
        if (lock(survey.id()) != SurveyLock.OK) {
            return CompletableFuture.completedFuture(new SubmitResult.ContentChanged());
        }
        if (!flow.isComplete()) {
            return CompletableFuture.failedFuture(new IllegalStateException(
                    "Survey " + survey.id() + " was submitted before every shown question was answered"));
        }
        ResponseSubmission submission = new ResponseSubmission(survey.id(), ContentHash.of(survey), player,
                flow.startedAt(), Instant.now(), AnswerRowInput.fromAnswers(flow.answers()));
        return this.exec.onDatabase(() -> this.backend.submit(submission));
    }

    @Override
    public @NotNull CompletableFuture<Set<String>> completed(@NotNull UUID player) {
        return this.exec.onDatabase(() -> this.backend.completedSurveys(player));
    }

    @Override
    public @NotNull CompletableFuture<Boolean> hasCompleted(@NotNull String surveyId, @NotNull UUID player) {
        return this.exec.onDatabase(() -> this.backend.hasResponded(surveyId, player));
    }

    @Override
    public @NotNull CompletableFuture<Map<String, Integer>> responseCounts() {
        return this.exec.onDatabase(this.backend::responseCounts);
    }

    @Override
    public @NotNull CompletableFuture<Integer> responseCount(@NotNull String surveyId) {
        return this.exec.onDatabase(() -> this.backend.responseCount(surveyId));
    }

    @Override
    public @NotNull CompletableFuture<SurveyReport> report(@NotNull String surveyId) {
        Optional<SurveyDefinition> found = this.store.get(surveyId);
        if (found.isEmpty()) {
            return CompletableFuture.failedFuture(noSurvey(surveyId));
        }
        SurveyDefinition survey = found.get();
        if (lock(surveyId) != SurveyLock.OK && !survey.anonymous()) {
            // The file no longer matches what players answered under (anonymous: true -> false
            // by hand, for example), so its anonymous flag cannot be trusted: hide names.
            survey = survey.withAnonymous(true);
        }
        SurveyDefinition reported = survey;
        CompletableFuture<SurveyReport> built = CompletableFuture.supplyAsync(
                () -> ReportBuilder.build(reported, this.backend.reportData(surveyId)), this.exec.database());
        // Names are looked up only for a survey that shows them; an anonymous report loses its
        // authors before anything reads it.
        return this.exec.onMainThread(reported.anonymous() ? built.thenApply(this::anonymised)
                : built.thenCompose(this::withNames));
    }

    /**
     * Removes what could tie an anonymous report's text answers to players, here and once, so no
     * reader has to: the author goes, and the answers are mixed, since submission order could be
     * matched against who was online. Every page of the report dialog reads this one report, so
     * paging never skips or repeats an answer; a publish or export fetches, and mixes, its own.
     */
    private SurveyReport anonymised(SurveyReport report) {
        return report.withQuestions(report.questions().stream().map(q -> {
            List<TextAnswer> texts = new ArrayList<>(q.texts().size());
            for (TextAnswer answer : q.texts()) {
                texts.add(new TextAnswer(answer.text(), null));
            }
            Collections.shuffle(texts, this.shuffler);
            return q.withTexts(texts);
        }).toList());
    }

    private CompletableFuture<SurveyReport> withNames(SurveyReport report) {
        Set<UUID> authors = report.questions().stream()
                .flatMap(question -> question.texts().stream())
                .map(TextAnswer::player)
                .collect(Collectors.toSet());
        if (authors.isEmpty()) {
            return CompletableFuture.completedFuture(report);
        }
        CompletableFuture<Map<UUID, Optional<String>>> lookup;
        try {
            lookup = this.names.namesOf(authors);
        } catch (RuntimeException e) {
            lookup = CompletableFuture.failedFuture(e);
        }
        return lookup.handle((found, error) -> {
            if (error != null) {
                // A report is still useful without names, so short UUIDs stand in for all of them.
                this.log.log(Level.WARNING, "Could not look up player names for survey '"
                        + report.survey().id() + "'", error);
            }
            Map<UUID, String> display = new HashMap<>();
            for (UUID author : authors) {
                Optional<String> name = found == null ? Optional.empty() : found.getOrDefault(author, Optional.empty());
                display.put(author, name.orElseGet(() -> shortForm(author)));
            }
            return report.withPlayerNames(display);
        });
    }

    /** Stands in for a player the server has never cached: enough to tell answers apart. */
    private static String shortForm(UUID player) {
        return player.toString().substring(0, 8) + "\u2026";
    }

    @Override
    public @NotNull CompletableFuture<Optional<Instant>> lastFeatured(@NotNull UUID player) {
        return this.exec.onDatabase(() -> this.backend.lastFeatured(player));
    }

    @Override
    public @NotNull CompletableFuture<Void> markFeatured(@NotNull UUID player) {
        return this.exec.onDatabase(() -> {
            this.backend.markFeatured(player, Instant.now());
            return (Void) null;
        });
    }
}
