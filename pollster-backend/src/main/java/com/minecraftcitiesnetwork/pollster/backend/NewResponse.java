package com.minecraftcitiesnetwork.pollster.backend;

import java.time.Instant;
import java.util.UUID;

/**
 * A response row to insert. Not a record: MyBatis writes the generated {@link #id} back into it, so
 * the id arrives with the insert instead of needing a second query.
 */
public final class NewResponse {

    private final String surveyId;
    private final UUID player;
    private final Instant startedAt;
    private final Instant submittedAt;
    private long id;

    public NewResponse(String surveyId, UUID player, Instant startedAt, Instant submittedAt) {
        this.surveyId = surveyId;
        this.player = player;
        this.startedAt = startedAt;
        this.submittedAt = submittedAt;
    }

    public String getSurveyId() {
        return this.surveyId;
    }

    public UUID getPlayer() {
        return this.player;
    }

    public Instant getStartedAt() {
        return this.startedAt;
    }

    public Instant getSubmittedAt() {
        return this.submittedAt;
    }

    /** The row's id, once inserted. */
    public long getId() {
        return this.id;
    }

    public void setId(long id) {
        this.id = id;
    }
}
