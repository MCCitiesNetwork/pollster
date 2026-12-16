package com.minecraftcitiesnetwork.pollster.listener;

import com.minecraftcitiesnetwork.pollster.CapturingLog;
import com.minecraftcitiesnetwork.pollster.Permissions;
import com.minecraftcitiesnetwork.pollster.SurveyService;
import com.minecraftcitiesnetwork.pollster.api.flow.SurveyFlow;
import com.minecraftcitiesnetwork.pollster.api.model.Option;
import com.minecraftcitiesnetwork.pollster.api.model.Question;
import com.minecraftcitiesnetwork.pollster.api.model.QuestionType;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyStatus;
import com.minecraftcitiesnetwork.pollster.backend.SurveyStateRecord;
import com.minecraftcitiesnetwork.pollster.config.Settings;
import com.minecraftcitiesnetwork.pollster.session.SessionRegistry;
import com.minecraftcitiesnetwork.pollster.ui.player.PlayerFlow;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class JoinListenerTest {

    private static final Instant NOW = Instant.parse("2026-10-22T12:00:00Z");

    /** A task handed to the scheduler, with its delay in ticks. */
    private record Scheduled(Runnable task, long ticks) {
    }

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final Plugin plugin = mock(Plugin.class);
    private final Server server = mock(Server.class);
    private final BukkitScheduler scheduler = mock(BukkitScheduler.class);
    private final SurveyService service = mock(SurveyService.class);
    private final SessionRegistry sessions = new SessionRegistry(this.clock);
    private final PlayerFlow flow = mock(PlayerFlow.class);
    private final Player player = mock(Player.class);
    private final UUID id = UUID.randomUUID();
    private final Set<String> granted = new HashSet<>(Set.of(Permissions.USE));
    private final List<SurveyDefinition> surveys = new ArrayList<>();
    private final List<Scheduled> scheduled = new ArrayList<>();
    private final CapturingLog log = new CapturingLog();
    private boolean online = true;
    private Settings settings = settings(true, Duration.ofSeconds(3), Duration.ofHours(24));
    private JoinListener listener;

    private static Settings settings(boolean onJoin, Duration delay, Duration cooldown) {
        return new Settings(new Settings.Featured(onJoin, delay, cooldown), null, 0, null, null);
    }

    private static SurveyDefinition survey(String id, boolean featured, boolean requiresPermission) {
        Question q = new Question("q", QuestionType.YES_NO, "Q", List.of(new Option("yes", "Yes")), true, 0, 0, null);
        return new SurveyDefinition(id, "Name", "", SurveyStatus.OPEN, false, featured, requiresPermission,
                List.of(), List.of(q));
    }

    @BeforeEach
    void setUp() {
        when(this.server.getScheduler()).thenReturn(this.scheduler);
        when(this.scheduler.runTaskLater(eq(this.plugin), any(Runnable.class), anyLong()))
                .thenAnswer(call -> {
                    this.scheduled.add(new Scheduled(call.getArgument(1), call.<Long>getArgument(2)));
                    return null;
                });
        when(this.player.getUniqueId()).thenReturn(this.id);
        when(this.player.getName()).thenReturn("Alex");
        when(this.player.isOnline()).thenAnswer(call -> this.online);
        when(this.player.hasPermission(anyString()))
                .thenAnswer(call -> this.granted.contains(call.<String>getArgument(0)));
        // The real service filters by status and lock as well; permission is the part that matters here.
        when(this.service.visibleTo(this.player)).thenAnswer(call -> this.surveys.stream()
                .filter(survey -> SurveyService.mayTake(this.player, survey)).toList());
        when(this.service.completed(this.id)).thenReturn(CompletableFuture.completedFuture(Set.of()));
        when(this.service.lastFeatured(this.id)).thenReturn(CompletableFuture.completedFuture(Optional.empty()));
        when(this.service.markFeatured(this.id)).thenReturn(CompletableFuture.completedFuture(null));
        when(this.service.cachedState(anyString())).thenReturn(Optional.empty());
        this.listener = new JoinListener(this.plugin, this.server, this.log.logger, this.service, this.sessions, this.flow,
                () -> this.settings, this.clock);
    }

    private void join() {
        PlayerJoinEvent event = mock(PlayerJoinEvent.class);
        when(event.getPlayer()).thenReturn(this.player);
        this.listener.onJoin(event);
    }

    /** Runs the one scheduled prompt, as the server would after the delay. */
    private void runScheduled() {
        assertEquals(1, this.scheduled.size());
        this.scheduled.get(0).task().run();
    }

    private void assertNotOffered() {
        assertTrue(this.scheduled.isEmpty(), "a prompt was scheduled");
        verify(this.flow, never()).openFeatured(any(), any());
        verify(this.service, never()).markFeatured(any());
    }

    // ---- offered -------------------------------------------------------------------------------

    @Test
    void featuredSurvey_isOfferedAfterTheDelayAndRecorded() {
        SurveyDefinition featured = survey("poll-featured", true, false);
        this.surveys.add(featured);
        join();
        assertEquals(60L, this.scheduled.get(0).ticks());
        verify(this.flow, never()).openFeatured(any(), any());
        runScheduled();
        verify(this.flow).openFeatured(this.player, featured);
        verify(this.service).markFeatured(this.id);
    }

    @Test
    void zeroDelay_stillWaitsOneTick() {
        this.settings = settings(true, Duration.ZERO, Duration.ofHours(24));
        this.surveys.add(survey("poll-featured", true, false));
        join();
        assertEquals(1L, this.scheduled.get(0).ticks());
    }

    @Test
    void subTickDelay_isRoundedDownToWholeTicks() {
        this.settings = settings(true, Duration.ofMillis(125), Duration.ofHours(24));
        this.surveys.add(survey("poll-featured", true, false));
        join();
        assertEquals(2L, this.scheduled.get(0).ticks());
    }

    @Test
    void theOldestOpenedFeaturedSurveyIsOffered() {
        SurveyDefinition newer = survey("poll-a", true, false);
        SurveyDefinition older = survey("poll-b", true, false);
        this.surveys.add(newer);
        this.surveys.add(older);
        when(this.service.cachedState("poll-a")).thenReturn(Optional.of(
                new SurveyStateRecord("poll-a", "h", NOW.minusSeconds(60), null)));
        when(this.service.cachedState("poll-b")).thenReturn(Optional.of(
                new SurveyStateRecord("poll-b", "h", NOW.minusSeconds(3600), null)));
        join();
        runScheduled();
        verify(this.flow).openFeatured(this.player, older);
    }

    @Test
    void aCompletedFeaturedSurveyIsSkippedForTheNextOne() {
        SurveyDefinition done = survey("poll-a", true, false);
        SurveyDefinition next = survey("poll-b", true, false);
        this.surveys.add(done);
        this.surveys.add(next);
        when(this.service.completed(this.id)).thenReturn(CompletableFuture.completedFuture(Set.of("poll-a")));
        join();
        runScheduled();
        verify(this.flow).openFeatured(this.player, next);
    }

    @Test
    void cooldown_offersAgainOnceItHasFullyPassed() {
        this.surveys.add(survey("poll-featured", true, false));
        when(this.service.lastFeatured(this.id))
                .thenReturn(CompletableFuture.completedFuture(Optional.of(NOW.minus(Duration.ofHours(24)))));
        join();
        assertEquals(1, this.scheduled.size());
    }

    @Test
    void zeroCooldown_offersEvenRightAfterTheLastPrompt() {
        this.settings = settings(true, Duration.ofSeconds(3), Duration.ZERO);
        this.surveys.add(survey("poll-featured", true, false));
        when(this.service.lastFeatured(this.id)).thenReturn(CompletableFuture.completedFuture(Optional.of(NOW)));
        join();
        assertEquals(1, this.scheduled.size());
    }

    @Test
    void permissionGatedSurvey_isOfferedWithItsNode() {
        SurveyDefinition gated = survey("poll-gated", true, true);
        this.surveys.add(gated);
        this.granted.add("pollster.survey.poll-gated");
        join();
        runScheduled();
        verify(this.flow).openFeatured(this.player, gated);
    }

    // ---- not offered ---------------------------------------------------------------------------

    @Test
    void disabled_doesNothing() {
        this.settings = settings(false, Duration.ofSeconds(3), Duration.ofHours(24));
        this.surveys.add(survey("poll-featured", true, false));
        join();
        verifyNoInteractions(this.service, this.scheduler, this.flow);
    }

    @Test
    void noFeaturedSurvey_doesNotQueryTheDatabase() {
        this.surveys.add(survey("poll-plain", false, false));
        join();
        assertNotOffered();
        verify(this.service, never()).completed(any());
        verify(this.service, never()).lastFeatured(any());
    }

    @Test
    void completedFeaturedSurvey_isNotOffered() {
        this.surveys.add(survey("poll-featured", true, false));
        when(this.service.completed(this.id))
                .thenReturn(CompletableFuture.completedFuture(Set.of("poll-featured")));
        join();
        assertNotOffered();
    }

    @Test
    void withinTheCooldown_isNotOffered() {
        this.surveys.add(survey("poll-featured", true, false));
        when(this.service.lastFeatured(this.id)).thenReturn(CompletableFuture.completedFuture(
                Optional.of(NOW.minus(Duration.ofHours(24)).plusSeconds(1))));
        join();
        assertNotOffered();
    }

    @Test
    void withoutPollsterUse_isNotOffered() {
        this.granted.clear();
        this.granted.add("pollster.survey.poll-featured");
        this.surveys.add(survey("poll-featured", true, false));
        join();
        assertNotOffered();
        verify(this.service, never()).completed(any());
    }

    @Test
    void permissionGatedSurvey_isNotOfferedWithoutItsNode() {
        this.surveys.add(survey("poll-gated", true, true));
        join();
        assertNotOffered();
    }

    @Test
    void nothingIsScheduledUntilTheDatabaseAnswers() {
        this.surveys.add(survey("poll-featured", true, false));
        CompletableFuture<Set<String>> completed = new CompletableFuture<>();
        when(this.service.completed(this.id)).thenReturn(completed);
        join();
        assertTrue(this.scheduled.isEmpty());
        completed.complete(Set.of());
        assertEquals(1, this.scheduled.size());
    }

    @Test
    void playerWhoLeftDuringTheDelay_isNotShownOrRecorded() {
        this.surveys.add(survey("poll-featured", true, false));
        join();
        this.online = false;
        runScheduled();
        verify(this.flow, never()).openFeatured(any(), any());
        verify(this.service, never()).markFeatured(any());
    }

    @Test
    void playerWhoStartedASurveyDuringTheDelay_isNotInterrupted() {
        SurveyDefinition other = survey("poll-other", false, false);
        this.surveys.add(survey("poll-featured", true, false));
        join();
        this.sessions.start(this.id, new SurveyFlow(other, p -> false, NOW), false);
        runScheduled();
        verify(this.flow, never()).openFeatured(any(), any());
        verify(this.service, never()).markFeatured(any());
    }

    // ---- failures ------------------------------------------------------------------------------

    @Test
    void completedLookupFailure_isLoggedAndNothingIsOffered() {
        this.surveys.add(survey("poll-featured", true, false));
        when(this.service.completed(this.id))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("database down")));
        join();
        assertNotOffered();
        assertEquals(1, this.log.atLeast(Level.WARNING).size());
    }

    @Test
    void lastFeaturedLookupFailure_isLoggedAndNothingIsOffered() {
        this.surveys.add(survey("poll-featured", true, false));
        when(this.service.lastFeatured(this.id))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("database down")));
        join();
        assertNotOffered();
        assertEquals(1, this.log.atLeast(Level.WARNING).size());
    }

    @Test
    void markFeaturedFailure_stillShowsThePromptAndIsLogged() {
        SurveyDefinition featured = survey("poll-featured", true, false);
        this.surveys.add(featured);
        when(this.service.markFeatured(this.id))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("database down")));
        join();
        runScheduled();
        verify(this.flow).openFeatured(this.player, featured);
        assertEquals(1, this.log.atLeast(Level.WARNING).size());
    }
}
