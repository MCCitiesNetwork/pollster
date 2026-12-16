package com.minecraftcitiesnetwork.pollster;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.minecraftcitiesnetwork.pollster.api.PollsterApi;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.Test;

class PollsterApiImplTest {

    private final SurveyService service = mock(SurveyService.class);
    private final PollsterApi api = new PollsterApiImpl(this.service);
    private final UUID player = UUID.randomUUID();

    private static SurveyDefinition survey(String id) {
        return new SurveyDefinition(id, "Name", "", SurveyStatus.OPEN, false, false, false, List.of(), List.of());
    }

    @Test
    void surveys_returnsWhatTheServiceReturns() {
        List<SurveyDefinition> all = List.of(survey("poll-a"), survey("poll-b"));
        when(this.service.surveys()).thenReturn(all);
        assertSame(all, this.api.surveys());
    }

    @Test
    void survey_passesTheIdThrough() {
        SurveyDefinition found = survey("poll-a");
        when(this.service.survey("poll-a")).thenReturn(Optional.of(found));
        assertEquals(Optional.of(found), this.api.survey("poll-a"));
        verify(this.service).survey("poll-a");
    }

    @Test
    void survey_unknownIdIsEmpty() {
        when(this.service.survey(anyString())).thenReturn(Optional.empty());
        assertEquals(Optional.empty(), this.api.survey("no-such-poll"));
    }

    @Test
    void hasCompleted_isTheServicesAnswerForThatSurveyAndPlayer() {
        when(this.service.hasCompleted("poll-a", this.player)).thenReturn(CompletableFuture.completedFuture(true));
        when(this.service.hasCompleted("poll-b", this.player)).thenReturn(CompletableFuture.completedFuture(false));
        assertTrue(this.api.hasCompleted("poll-a", this.player).join());
        assertFalse(this.api.hasCompleted("poll-b", this.player).join());
        verify(this.service, never()).survey(anyString());
    }

    @Test
    void hasCompleted_failedLookupFailsTheFutureWithTheOriginalCause() {
        IllegalStateException cause = new IllegalStateException("database down");
        when(this.service.hasCompleted("poll-a", this.player)).thenReturn(CompletableFuture.failedFuture(cause));
        CompletableFuture<Boolean> result = this.api.hasCompleted("poll-a", this.player);
        assertTrue(result.isCompletedExceptionally());
        CompletionException thrown = assertThrows(CompletionException.class, result::join);
        assertSame(cause, thrown.getCause());
    }

    @Test
    void hasCompleted_completesWhenTheLookupCompletes() {
        CompletableFuture<Boolean> pending = new CompletableFuture<>();
        when(this.service.hasCompleted("poll-a", this.player)).thenReturn(pending);
        CompletableFuture<Boolean> result = this.api.hasCompleted("poll-a", this.player);
        assertFalse(result.isDone());
        pending.complete(true);
        assertTrue(result.join());
    }
}
