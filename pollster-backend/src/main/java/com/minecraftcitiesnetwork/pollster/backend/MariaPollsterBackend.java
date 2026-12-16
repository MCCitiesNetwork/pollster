package com.minecraftcitiesnetwork.pollster.backend;

import com.minecraftcitiesnetwork.pollster.api.report.QuestionTally;
import com.minecraftcitiesnetwork.pollster.api.report.ReportData;
import com.minecraftcitiesnetwork.pollster.api.report.TextAnswer;
import com.minecraftcitiesnetwork.pollster.api.result.OpenResult;
import com.minecraftcitiesnetwork.pollster.api.result.SubmitResult;
import com.minecraftcitiesnetwork.pollster.backend.mapper.AnswerMapper;
import com.minecraftcitiesnetwork.pollster.backend.mapper.PlayerStateMapper;
import com.minecraftcitiesnetwork.pollster.backend.mapper.ReportMapper;
import com.minecraftcitiesnetwork.pollster.backend.mapper.ResponseMapper;
import com.minecraftcitiesnetwork.pollster.backend.mapper.SurveyStateMapper;
import org.apache.ibatis.session.SqlSession;

import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

public final class MariaPollsterBackend implements PollsterBackend {

    /** MariaDB and MySQL's error code for a duplicate unique or primary key. */
    private static final int DUPLICATE_KEY = 1062;

    private final PollsterDatabase database;

    public MariaPollsterBackend(PollsterDatabase database) {
        this.database = database;
    }

    @Override
    public OpenResult open(String surveyId, String contentHash, Instant now) {
        // A plain insert, so a value the column cannot hold is an error; INSERT IGNORE stored it cut short.
        try (SqlSession session = this.database.openSession()) {
            if (!insertedUnlessDuplicate(session,
                    () -> session.getMapper(SurveyStateMapper.class).insert(surveyId, contentHash, now))) {
                return new OpenResult.AlreadyOpened();
            }
            session.commit();
            return new OpenResult.Opened();
        }
    }

    @Override
    public void close(String surveyId, Instant now) {
        try (SqlSession session = this.database.openSession()) {
            session.getMapper(SurveyStateMapper.class).close(surveyId, now);
            session.commit();
        }
    }

    @Override
    public void reopen(String surveyId) {
        try (SqlSession session = this.database.openSession()) {
            session.getMapper(SurveyStateMapper.class).reopen(surveyId);
            session.commit();
        }
    }

    @Override
    public Optional<SurveyStateRecord> state(String surveyId) {
        try (SqlSession session = this.database.openSession()) {
            return Optional.ofNullable(session.getMapper(SurveyStateMapper.class).select(surveyId));
        }
    }

    @Override
    public Map<String, SurveyStateRecord> states() {
        try (SqlSession session = this.database.openSession()) {
            return session.getMapper(SurveyStateMapper.class).selectAll().stream()
                    .collect(Collectors.toUnmodifiableMap(SurveyStateRecord::surveyId, Function.identity()));
        }
    }

    @Override
    public SubmitResult submit(ResponseSubmission submission) {
        try (SqlSession session = this.database.openSession()) {
            // Locking the state row serializes submits for one survey, so the checks below cannot
            // race with a close or a second click.
            SurveyStateRecord state = session.getMapper(SurveyStateMapper.class)
                    .selectForUpdate(submission.surveyId());
            if (state == null || state.closedAt() != null) {
                session.rollback();
                return new SubmitResult.SurveyNotOpen();
            }
            if (!state.contentHash().equals(submission.contentHash())) {
                session.rollback();
                return new SubmitResult.ContentChanged();
            }
            ResponseMapper responses = session.getMapper(ResponseMapper.class);
            NewResponse row = new NewResponse(submission.surveyId(), submission.player(),
                    submission.startedAt(), submission.submittedAt());
            if (!insertedUnlessDuplicate(session, () -> responses.insert(row))) {
                return new SubmitResult.AlreadyResponded();
            }
            long responseId = row.getId();
            if (!submission.answers().isEmpty()) {
                session.getMapper(AnswerMapper.class).insertAll(responseId, submission.answers());
            }
            session.commit();
            return new SubmitResult.Saved(responseId);
        }
    }

    /**
     * Runs {@code insert}, and on a duplicate key rolls the session back and returns false. Any other
     * error is thrown as it came.
     */
    private static boolean insertedUnlessDuplicate(SqlSession session, Runnable insert) {
        try {
            insert.run();
            return true;
        } catch (RuntimeException ex) {
            if (isDuplicateKey(ex)) {
                session.rollback();
                return false;
            }
            throw ex;
        }
    }

    /**
     * Only a duplicate key: other integrity errors (a NOT NULL column left empty) are bugs, not a
     * second response. MyBatis may wrap the driver's exception, so the whole cause chain is searched.
     */
    private static boolean isDuplicateKey(Throwable throwable) {
        for (Throwable t = throwable; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql && sql.getErrorCode() == DUPLICATE_KEY) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean hasResponded(String surveyId, UUID player) {
        try (SqlSession session = this.database.openSession()) {
            return session.getMapper(ResponseMapper.class).exists(surveyId, player);
        }
    }

    @Override
    public int responseCount(String surveyId) {
        try (SqlSession session = this.database.openSession()) {
            return session.getMapper(ResponseMapper.class).countBySurvey(surveyId);
        }
    }

    @Override
    public Set<String> completedSurveys(UUID player) {
        try (SqlSession session = this.database.openSession()) {
            return new HashSet<>(session.getMapper(ResponseMapper.class).surveysCompletedBy(player));
        }
    }

    @Override
    public Map<String, Integer> responseCounts() {
        try (SqlSession session = this.database.openSession()) {
            Map<String, Integer> counts = new HashMap<>();
            for (Map<String, Object> row : session.getMapper(ResponseMapper.class).counts()) {
                counts.put((String) row.get("surveyId"), ((Number) row.get("total")).intValue());
            }
            return counts;
        }
    }

    @Override
    public void deleteSurveyData(String surveyId) {
        try (SqlSession session = this.database.openSession()) {
            // The state row first, as submit takes it: taking the response locks first deadlocked
            // with a submit that held the state row and waited to insert a response.
            SurveyStateMapper states = session.getMapper(SurveyStateMapper.class);
            states.selectForUpdate(surveyId);
            session.getMapper(ResponseMapper.class).deleteBySurvey(surveyId);
            states.delete(surveyId);
            session.commit();
        }
    }

    @Override
    public Optional<Instant> lastFeatured(UUID player) {
        try (SqlSession session = this.database.openSession()) {
            return Optional.ofNullable(session.getMapper(PlayerStateMapper.class).lastFeatured(player));
        }
    }

    @Override
    public ReportData reportData(String surveyId) {
        try (SqlSession session = this.database.openSession()) {
            ReportMapper mapper = session.getMapper(ReportMapper.class);
            Map<String, Object> summary = mapper.summary(surveyId);
            int participants = ((Number) summary.get("participants")).intValue();
            Object average = summary.get("averageSeconds");
            OptionalDouble averageSeconds = average == null
                    ? OptionalDouble.empty() : OptionalDouble.of(((Number) average).doubleValue());

            Map<String, int[]> counts = new LinkedHashMap<>();
            for (Map<String, Object> row : mapper.respondentCounts(surveyId)) {
                counts.put((String) row.get("questionKey"), new int[]{
                        ((Number) row.get("answered")).intValue(), ((Number) row.get("skipped")).intValue()});
            }
            Map<String, Map<String, Integer>> votes = new HashMap<>();
            for (Map<String, Object> row : mapper.optionVotes(surveyId)) {
                votes.computeIfAbsent((String) row.get("questionKey"), k -> new LinkedHashMap<>())
                        .put((String) row.get("optionKey"), ((Number) row.get("votes")).intValue());
            }
            Map<String, Map<Integer, Integer>> selections = new HashMap<>();
            for (Map<String, Object> row : mapper.selectionCounts(surveyId)) {
                selections.computeIfAbsent((String) row.get("questionKey"), k -> new HashMap<>())
                        .put(((Number) row.get("selections")).intValue(),
                                ((Number) row.get("respondents")).intValue());
            }
            Map<String, List<TextAnswer>> texts = new HashMap<>();
            for (TextAnswerRow row : mapper.texts(surveyId)) {
                texts.computeIfAbsent(row.questionKey(), k -> new ArrayList<>())
                        .add(new TextAnswer(row.textValue(), row.player()));
            }

            Map<String, QuestionTally> tallies = new HashMap<>();
            counts.forEach((key, pair) -> tallies.put(key, new QuestionTally(pair[0], pair[1],
                    votes.getOrDefault(key, Map.of()), selections.getOrDefault(key, Map.of()),
                    texts.getOrDefault(key, List.of()))));
            return new ReportData(participants, averageSeconds, tallies);
        }
    }

    @Override
    public void markFeatured(UUID player, Instant now) {
        try (SqlSession session = this.database.openSession()) {
            session.getMapper(PlayerStateMapper.class).upsertFeatured(player, now);
            session.commit();
        }
    }
}
