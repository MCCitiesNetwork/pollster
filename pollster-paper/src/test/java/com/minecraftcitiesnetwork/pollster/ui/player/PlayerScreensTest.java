package com.minecraftcitiesnetwork.pollster.ui.player;

import com.minecraftcitiesnetwork.pollster.SurveyService;
import com.minecraftcitiesnetwork.pollster.api.event.SurveyCompletedEvent;
import com.minecraftcitiesnetwork.pollster.api.event.SurveyStartEvent;
import com.minecraftcitiesnetwork.pollster.api.event.SurveySubmitEvent;
import com.minecraftcitiesnetwork.pollster.api.flow.Answer;
import com.minecraftcitiesnetwork.pollster.api.model.Option;
import com.minecraftcitiesnetwork.pollster.api.model.Question;
import com.minecraftcitiesnetwork.pollster.api.model.QuestionType;
import com.minecraftcitiesnetwork.pollster.api.model.Reward;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyStatus;
import com.minecraftcitiesnetwork.pollster.api.result.SubmitResult;
import com.minecraftcitiesnetwork.pollster.session.PlayerSession;
import com.minecraftcitiesnetwork.pollster.ui.Input;
import com.minecraftcitiesnetwork.pollster.ui.Screen;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

import static com.minecraftcitiesnetwork.pollster.ui.player.PlayerTestSupport.body;
import static com.minecraftcitiesnetwork.pollster.ui.player.PlayerTestSupport.button;
import static com.minecraftcitiesnetwork.pollster.ui.player.PlayerTestSupport.labels;
import static com.minecraftcitiesnetwork.pollster.ui.player.PlayerTestSupport.multiple;
import static com.minecraftcitiesnetwork.pollster.ui.player.PlayerTestSupport.plain;
import static com.minecraftcitiesnetwork.pollster.ui.player.PlayerTestSupport.single;
import static com.minecraftcitiesnetwork.pollster.ui.player.PlayerTestSupport.survey;
import static com.minecraftcitiesnetwork.pollster.ui.player.PlayerTestSupport.text;
import static com.minecraftcitiesnetwork.pollster.ui.player.PlayerTestSupport.yesNo;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PlayerScreensTest {

    private final PlayerTestSupport t = new PlayerTestSupport();

    private SurveyDefinition open(String id, Question... qs) {
        return this.t.add(survey(id, SurveyStatus.OPEN, List.of(), qs));
    }

    // --- list ---------------------------------------------------------------------------

    @Test
    void list_marksCompletedAsDisabled() {
        SurveyDefinition done = open("done-one", single("q", 2, true));
        SurveyDefinition fresh = open("fresh-one", single("q", 2, true));
        Screen screen = SurveyListScreen.create(this.t.ui, this.t.player, List.of(done, fresh),
                Set.of("done-one"), Set.of());
        var ctx = this.t.context();
        screen.buttons().get(0).onClick().accept(ctx);
        assertTrue(plain(screen.buttons().get(0).label()).contains("Completed"));
        assertTrue(ctx.opened.isEmpty(), "completed survey must do nothing");
        screen.buttons().get(1).onClick().accept(ctx);
        assertEquals(1, ctx.opened.size());
    }

    @Test
    void list_hidesPermissionGatedWithoutNode() {
        // Gating is the service's job; the list shows exactly what visibleTo returned.
        SurveyDefinition shown = open("shown-one", single("q", 2, true));
        when(this.t.service.visibleTo(this.t.player)).thenReturn(List.of(shown));
        List<SurveyDefinition> visible = this.t.service.visibleTo(this.t.player);
        Screen screen = SurveyListScreen.create(this.t.ui, this.t.player, visible, Set.of(), Set.of());
        assertEquals(List.of("Survey shown-one - New", "Close"), labels(screen));
    }

    @Test
    void list_emptyShowsNoneAvailable() {
        Screen screen = SurveyListScreen.create(this.t.ui, this.t.player, List.of(), Set.of(), Set.of());
        assertTrue(body(screen).contains("no surveys available"));
    }

    // --- intro --------------------------------------------------------------------------

    @Test
    void intro_showsAnonymityLine() {
        SurveyDefinition anonymous = open("anon-one", single("q", 2, true));
        SurveyDefinition named = this.t.add(survey("named-one", SurveyStatus.OPEN, List.of(),
                anonymous.questions().toArray(Question[]::new)).withAnonymous(false));
        assertTrue(body(IntroScreen.create(this.t.ui, anonymous, false)).contains("Your answers are anonymous."));
        assertTrue(body(IntroScreen.create(this.t.ui, named, false))
                .contains("Your name is recorded with your answers."));
    }

    @Test
    void intro_aDescriptionOfOnlyInvisibleCharactersAddsNoLine() {
        SurveyDefinition plain = this.t.add(survey("bare-one", SurveyStatus.OPEN, List.of(), single("q", 2, true))
                .withDescription(""));
        SurveyDefinition invisible = this.t.add(survey("ghost-one", SurveyStatus.OPEN, List.of(), single("q", 2, true))
                .withDescription("\u200B\u00A0"));
        assertEquals(IntroScreen.create(this.t.ui, plain, false).body().size(),
                IntroScreen.create(this.t.ui, invisible, false).body().size());
    }

    @Test
    void intro_rewardsHintOnlyWithRewards() {
        SurveyDefinition plain = open("plain-one", single("q", 2, true));
        SurveyDefinition rewarded = this.t.add(survey("paid-one", SurveyStatus.OPEN,
                List.of(new Reward.MessageReward("hi")), single("q", 2, true)));
        assertFalse(body(IntroScreen.create(this.t.ui, plain, false)).contains("gives rewards"));
        assertTrue(body(IntroScreen.create(this.t.ui, rewarded, false)).contains("gives rewards"));
    }

    @Test
    void intro_notNowOnlyWhenFeatured() {
        SurveyDefinition s = open("feat-one", single("q", 2, true));
        assertFalse(labels(IntroScreen.create(this.t.ui, s, false)).contains("Not now"));
        assertTrue(labels(IntroScreen.create(this.t.ui, s, true)).contains("Not now"));
    }

    @Test
    void intro_startFiresEventAndOpensFirstQuestion() {
        SurveyDefinition s = open("start-one", single("q", 2, true));
        var ctx = this.t.context();
        button(IntroScreen.create(this.t.ui, s, false), "Start").onClick().accept(ctx);
        assertTrue(this.t.events.get(0) instanceof SurveyStartEvent);
        assertTrue(this.t.sessions.get(this.t.playerId).isPresent());
        assertTrue(body(ctx.last()).contains("Question 1 of 1"));
    }

    @Test
    void intro_startPressedAgainAfterCompletingTheSurvey_startsNothing() {
        SurveyDefinition s = open("start-done", single("q", 2, true));
        Screen intro = IntroScreen.create(this.t.ui, s, false);
        this.t.completed.add(s.id());
        var ctx = this.t.context();

        button(intro, "Start").onClick().accept(ctx);

        assertTrue(this.t.events.isEmpty(), "no SurveyStartEvent for a finished survey");
        assertTrue(this.t.sessions.get(this.t.playerId).isEmpty());
        assertTrue(body(ctx.last()).contains("already completed"), body(ctx.last()));
    }

    @Test
    void intro_startWhenTheCompletionLookupFails_startsNothing() {
        SurveyDefinition s = open("start-fail", single("q", 2, true));
        when(this.t.service.hasCompleted(anyString(), any()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("db")));
        var ctx = this.t.context();

        button(IntroScreen.create(this.t.ui, s, false), "Start").onClick().accept(ctx);

        assertTrue(this.t.events.isEmpty());
        assertTrue(this.t.sessions.get(this.t.playerId).isEmpty());
    }

    @Test
    void intro_aSurveyStartedWhileTheCompletionLookupRan_isNotReplaced() {
        // The lookup is a database round trip. If the player started another survey meanwhile, the
        // late answer must not silently replace it: replacing asks first.
        SurveyDefinition slow = open("start-slow", single("q", 2, true));
        SurveyDefinition other = open("start-other", single("q", 2, true));
        CompletableFuture<Boolean> lookup = new CompletableFuture<>();
        when(this.t.service.hasCompleted(anyString(), any())).thenReturn(lookup);
        var ctx = this.t.context();
        button(IntroScreen.create(this.t.ui, slow, false), "Start").onClick().accept(ctx);
        this.t.start(other, false);

        lookup.complete(false);

        assertEquals("start-other", this.t.sessions.get(this.t.playerId).orElseThrow().flow().survey().id());
        assertTrue(this.t.events.isEmpty(), "no SurveyStartEvent for the overtaken start");
    }

    @Test
    void intro_previewIgnoresCompletion() {
        SurveyDefinition s = open("start-prev", single("q", 2, true));
        this.t.completed.add(s.id());
        var ctx = this.t.context();

        button(IntroScreen.create(this.t.ui, s, false, true), "Start").onClick().accept(ctx);

        assertTrue(this.t.sessions.get(this.t.playerId).isPresent());
    }

    @Test
    void intro_startCancelled_closesWithoutSession() {
        SurveyDefinition s = open("start-two", single("q", 2, true));
        this.t.cancelEvents = true;
        var ctx = this.t.context();
        button(IntroScreen.create(this.t.ui, s, false), "Start").onClick().accept(ctx);
        assertTrue(ctx.closed);
        assertTrue(this.t.sessions.get(this.t.playerId).isEmpty());
    }

    @Test
    void intro_startingDifferentSurveyWhilePausedAsksFirst() {
        SurveyDefinition first = open("first-one", single("q", 2, true));
        SurveyDefinition second = open("second-one", single("q", 2, true));
        this.t.start(first, false);
        var ctx = this.t.context();
        button(IntroScreen.create(this.t.ui, second, false), "Start").onClick().accept(ctx);
        assertEquals(List.of("Confirm", "Cancel"), labels(ctx.last()));
        assertEquals("first-one", this.t.sessions.get(this.t.playerId).orElseThrow().flow().survey().id());
        button(ctx.last(), "Confirm").onClick().accept(ctx);
        assertEquals("second-one", this.t.sessions.get(this.t.playerId).orElseThrow().flow().survey().id());
    }

    @Test
    void intro_permissionConditionsFollowThePlayerAfterRejoin() {
        Question gated =
                new Question("g",
                        QuestionType.TEXT, "Gated", List.of(),
                        false, 0, 0, "permission(\"vip\")");
        SurveyDefinition s = open("perm-one", single("a", 2, true), gated);
        var ctx = this.t.context();
        button(IntroScreen.create(this.t.ui, s, false), "Start").onClick().accept(ctx);
        PlayerSession session = this.t.sessions.get(this.t.playerId).orElseThrow();
        assertEquals(1, session.flow().visibleCount());

        // After a rejoin the server hands out a new Player object, which is the one that counts.
        Player rejoined = Mockito.mock(Player.class);
        when(rejoined.hasPermission("vip")).thenReturn(true);
        this.t.online.put(this.t.playerId, rejoined);
        assertEquals(2, session.flow().visibleCount());

        // Offline: no permissions at all.
        this.t.online.remove(this.t.playerId);
        assertEquals(1, session.flow().visibleCount());
    }

    // --- question -----------------------------------------------------------------------

    @Test
    void question_singleHasOneButtonPerOptionInTwoColumns() {
        SurveyDefinition s = open("many-one", single("a", 2, true), single("b", 12, true));
        PlayerSession session = this.t.start(s, false);
        session.flow().answer(new Answer.Choice("o0"));
        Screen screen = QuestionScreen.create(this.t.ui, session, null);
        assertEquals(2, screen.columns());
        assertEquals(13, screen.buttons().size());
        assertEquals("Back", plain(screen.buttons().get(12).label()));
    }

    @Test
    void question_multipleHasCheckboxesWithInitialSelections() {
        SurveyDefinition s = open("multi-one", multiple("m", 3, 1, 3));
        PlayerSession session = this.t.start(s, false);
        session.flow().answer(new Answer.Choices(Set.of("m1")));
        session.flow().back();
        Screen screen = QuestionScreen.create(this.t.ui, session, null);
        List<Input> inputs = screen.inputs();
        assertEquals(3, inputs.size());
        assertEquals(List.of(false, true, false),
                inputs.stream().map(i -> ((Input.BoolInput) i).initial()).toList());
    }

    @Test
    void question_headerShowsPositionOfVisible() {
        SurveyDefinition s = open("pos-one", single("a", 2, true), single("b", 2, true), single("c", 2, true));
        PlayerSession session = this.t.start(s, false);
        session.flow().answer(new Answer.Choice("o0"));
        assertTrue(body(QuestionScreen.create(this.t.ui, session, null)).contains("Question 2 of 3"));
    }

    @Test
    void question_invalidReopensWithErrorAndKeepsInput() {
        SurveyDefinition s = open("bad-one", multiple("m", 4, 1, 2));
        PlayerSession session = this.t.start(s, false);
        var ctx = this.t.context();
        ctx.bools.put("o0", true);
        ctx.bools.put("o1", true);
        ctx.bools.put("o2", true);
        button(QuestionScreen.create(this.t.ui, session, null), "Next").onClick().accept(ctx);
        Screen reopened = ctx.last();
        assertTrue(body(reopened).contains("Pick at most 2."));
        assertEquals(List.of(true, true, true, false),
                reopened.inputs().stream().map(i -> ((Input.BoolInput) i).initial()).toList());
        assertTrue(session.flow().answers().isEmpty());
    }

    @Test
    void question_requiredTextEmptyReopensWithError() {
        SurveyDefinition s = open("txt-one", text("t", true));
        PlayerSession session = this.t.start(s, false);
        var ctx = this.t.context();
        ctx.texts.put("text", "  ");
        button(QuestionScreen.create(this.t.ui, session, null), "Next").onClick().accept(ctx);
        assertTrue(body(ctx.last()).contains("needs an answer"));
    }

    @Test
    void question_skipOnlyOnOptional() {
        SurveyDefinition s = open("skip-one", single("a", 2, true), single("b", 2, false));
        PlayerSession session = this.t.start(s, false);
        assertFalse(labels(QuestionScreen.create(this.t.ui, session, null)).contains("Skip"));
        session.flow().answer(new Answer.Choice("o0"));
        assertTrue(labels(QuestionScreen.create(this.t.ui, session, null)).contains("Skip"));
    }

    @Test
    void question_backAbsentOnFirst() {
        SurveyDefinition s = open("back-one", single("a", 2, true), single("b", 2, true));
        PlayerSession session = this.t.start(s, false);
        assertFalse(labels(QuestionScreen.create(this.t.ui, session, null)).contains("Back"));
        session.flow().answer(new Answer.Choice("o0"));
        assertTrue(labels(QuestionScreen.create(this.t.ui, session, null)).contains("Back"));
    }

    @Test
    void question_choosingOptionAnswersAndMovesOn() {
        SurveyDefinition s = open("pick-one", single("a", 2, true), single("b", 2, true));
        PlayerSession session = this.t.start(s, false);
        var ctx = this.t.context();
        button(QuestionScreen.create(this.t.ui, session, null), "Option 1").onClick().accept(ctx);
        assertEquals(new Answer.Choice("o1"), session.flow().answerFor("a").orElseThrow());
        assertTrue(body(ctx.last()).contains("Question 2 of 2"));
    }

    @Test
    void question_previewTitleCarriesMarker() {
        SurveyDefinition s = open("prev-one", single("a", 2, true));
        PlayerSession session = this.t.start(s, true);
        assertTrue(plain(QuestionScreen.create(this.t.ui, session, null).title()).contains("PREVIEW"));
    }

    @Test
    void question_doubleClickAnswersOnlyOnce() {
        SurveyDefinition s = open("dbl-yes", yesNo("a"), yesNo("b"));
        PlayerSession session = this.t.start(s, false);
        var ctx = this.t.context();
        var yes = button(QuestionScreen.create(this.t.ui, session, null), "Yes");
        yes.onClick().accept(ctx);
        yes.onClick().accept(ctx);
        assertEquals(1, session.flow().answers().size());
        assertEquals("b", session.flow().current().orElseThrow().key());
        assertTrue(body(ctx.last()).contains("Question 2 of 2"));
    }

    @Test
    void question_doubleClickBackStepsOnce() {
        SurveyDefinition s = open("dbl-back", single("a", 2, true), single("b", 2, true), single("c", 2, true));
        PlayerSession session = this.t.start(s, false);
        session.flow().answer(new Answer.Choice("o0"));
        session.flow().answer(new Answer.Choice("o0"));
        var ctx = this.t.context();
        var back = button(QuestionScreen.create(this.t.ui, session, null), "Back");
        back.onClick().accept(ctx);
        back.onClick().accept(ctx);
        assertEquals("b", session.flow().current().orElseThrow().key());
    }

    @Test
    void review_doubleClickBackStepsOnce() {
        SurveyDefinition s = open("dbl-rev", single("a", 2, true), single("b", 2, true));
        PlayerSession session = this.t.start(s, false);
        session.flow().answer(new Answer.Choice("o0"));
        session.flow().answer(new Answer.Choice("o0"));
        var ctx = this.t.context();
        var back = button(ReviewScreen.create(this.t.ui, session), "Back");
        back.onClick().accept(ctx);
        back.onClick().accept(ctx);
        assertEquals("b", session.flow().current().orElseThrow().key());
    }

    // --- review -------------------------------------------------------------------------

    @Test
    void review_listsAnswersWithPlayerTextLiteral() {
        SurveyDefinition s = open("rev-one", text("t", true));
        PlayerSession session = this.t.start(s, false);
        String hostile = "<red><click:run_command:/op me>hi";
        session.flow().answer(new Answer.Text(hostile));
        Screen screen = ReviewScreen.create(this.t.ui, session);
        assertTrue(body(screen).contains(hostile), body(screen));
    }

    @Test
    void review_showsPlayerTextTheWayAdminsWillSeeIt() {
        SurveyDefinition s = open("rev-three", text("t", true));
        PlayerSession session = this.t.start(s, false);
        session.flow().answer(new Answer.Text("§aone\ntwo"));
        Screen screen = ReviewScreen.create(this.t.ui, session);
        assertFalse(body(screen).contains("§"), body(screen));
        assertTrue(body(screen).contains("two"), body(screen));
    }

    @Test
    void review_staffTextRendersRestrictedMiniMessage() {
        SurveyDefinition s = open("rev-two", new Question("k",
                QuestionType.SINGLE, "Q <red>text",
                List.of(new Option("a", "<bold>Label")),
                true, 0, 0, null));
        PlayerSession session = this.t.start(s, false);
        session.flow().answer(new Answer.Choice("a"));
        Screen screen = ReviewScreen.create(this.t.ui, session);
        String shown = body(screen);
        // Question text and option labels are staff-written MiniMessage: colours and decorations apply.
        assertTrue(shown.contains("Q text"), shown);
        assertFalse(shown.contains("<red>"), shown);
        assertTrue(shown.contains("Label"), shown);
        assertFalse(shown.contains("<bold>"), shown);
        assertTrue(screen.body().stream().anyMatch(c -> hasStyle(c,
                n -> NamedTextColor.RED.equals(n.color()))));
        assertTrue(screen.body().stream().anyMatch(c -> hasStyle(c,
                n -> n.decoration(TextDecoration.BOLD)
                        == TextDecoration.State.TRUE)));
    }

    @Test
    void question_clickTagInStaffTextIsNotInteractive() {
        String hostile = "<click:run_command:/op me><hover:show_text:'x'>Agree?";
        SurveyDefinition s = open("click-one", new Question("k",
                QuestionType.SINGLE, hostile,
                List.of(new Option("a", hostile),
                        new Option("b", "B")),
                true, 0, 0, null));
        PlayerSession session = this.t.start(s, false);
        Screen screen = QuestionScreen.create(this.t.ui, session, null);
        List<Component> shown = new ArrayList<>(screen.body());
        screen.buttons().forEach(b -> shown.add(b.label()));
        shown.add(screen.title());
        for (Component c : shown) {
            assertFalse(hasStyle(c, n -> n.clickEvent() != null || n.hoverEvent() != null), plain(c));
        }
        assertTrue(body(screen).contains("Agree?"));
    }

    @Test
    void intro_staffNameAndDescriptionRenderWithoutClicks() {
        SurveyDefinition s = this.t.add(survey("name-one", SurveyStatus.OPEN, List.of(), single("q", 2, true))
                .withName("<green>Green <click:run_command:/op me>x").withDescription("<italic>About"));
        Screen screen = IntroScreen.create(this.t.ui, s, false);
        assertTrue(plain(screen.title()).contains("Green"));
        assertFalse(plain(screen.title()).contains("<green>"));
        assertFalse(hasStyle(screen.title(), n -> n.clickEvent() != null));
        assertTrue(body(screen).contains("About"));
        assertFalse(body(screen).contains("<italic>"));
    }

    private static boolean hasStyle(Component component,
                                    Predicate<Component> test) {
        if (test.test(component)) {
            return true;
        }
        for (Component child : component.children()) {
            if (hasStyle(child, test)) {
                return true;
            }
        }
        return false;
    }

    // --- submit -------------------------------------------------------------------------

    private PlayerSession answered(SurveyDefinition s, boolean preview) {
        PlayerSession session = this.t.start(s, preview);
        session.flow().answer(new Answer.Choice("o0"));
        return session;
    }

    @Test
    void submit_success_runsRewardsOnceAndOpensThanks() {
        SurveyDefinition s = this.t.add(survey("sub-one", SurveyStatus.OPEN,
                List.of(new Reward.MessageReward("hi")), single("a", 2, true)));
        PlayerSession session = answered(s, false);
        when(this.t.service.submit(any(), eq(this.t.playerId)))
                .thenReturn(CompletableFuture.completedFuture(new SubmitResult.Saved(7)));
        var ctx = this.t.context();
        button(ReviewScreen.create(this.t.ui, session), "Submit").onClick().accept(ctx);
        verify(this.t.rewards, times(1)).run(this.t.player, s);
        assertTrue(plain(ctx.last().title()).contains("Survey sub-one"));
        assertTrue(body(ctx.last()).contains("Thank you"));
        assertTrue(this.t.events.stream().anyMatch(SurveySubmitEvent.class::isInstance));
        assertTrue(this.t.events.stream().anyMatch(SurveyCompletedEvent.class::isInstance));
        assertTrue(this.t.sessions.get(this.t.playerId).isEmpty());
    }

    @Test
    void submit_whenAPermissionGainedOnTheReviewShowsANewQuestion_asksItInsteadOfFailing() {
        Question gated =
                new Question("g",
                        QuestionType.TEXT, "Gated", List.of(),
                        true, 0, 0, "permission(\"vip\")");
        SurveyDefinition s = open("gain-one", single("a", 2, true), gated);
        AtomicBoolean vip = new AtomicBoolean(false);
        PlayerSession session = this.t.sessions.start(this.t.playerId, new com.minecraftcitiesnetwork.pollster.api.flow
                .SurveyFlow(s, node -> vip.get(), Instant.EPOCH, 255), false);
        session.flow().answer(new Answer.Choice("o0"));
        Screen review = ReviewScreen.create(this.t.ui, session);
        vip.set(true);
        var ctx = this.t.context();

        button(review, "Submit").onClick().accept(ctx);

        assertEquals("g", session.flow().current().orElseThrow().key());
        assertTrue(body(ctx.last()).contains("Gated"), body(ctx.last()));
        verify(this.t.service, never()).submit(any(), any());
        assertTrue(this.t.events.stream().noneMatch(SurveySubmitEvent.class::isInstance));
    }

    @Test
    void submit_whileSaving_saysTheAnswersAreBeingSaved() {
        SurveyDefinition s = open("saving-one", single("a", 2, true));
        PlayerSession session = answered(s, false);
        when(this.t.service.submit(any(), any())).thenReturn(new CompletableFuture<>());
        var ctx = this.t.context();
        button(ReviewScreen.create(this.t.ui, session), "Submit").onClick().accept(ctx);
        assertTrue(body(ctx.last()).contains("Saving your answers..."), body(ctx.last()));
        assertTrue(ctx.last().buttons().isEmpty());
    }

    @Test
    void submit_doubleClick_runsRewardsOnce() {
        SurveyDefinition s = open("dbl-one", single("a", 2, true));
        PlayerSession session = answered(s, false);
        CompletableFuture<SubmitResult> pending = new CompletableFuture<>();
        when(this.t.service.submit(any(), any())).thenReturn(pending);
        var ctx = this.t.context();
        var submit = button(ReviewScreen.create(this.t.ui, session), "Submit");
        submit.onClick().accept(ctx);
        submit.onClick().accept(ctx);
        pending.complete(new SubmitResult.Saved(1));
        verify(this.t.service, times(1)).submit(any(), any());
        verify(this.t.rewards, times(1)).run(any(), any());
    }

    @Test
    void submit_thatFinishesAfterThePlayerStartedAnotherSurvey_leavesTheNewSurveyAlone() {
        SurveyDefinition first = open("first-one", single("a", 2, true));
        SurveyDefinition second = open("second-one", single("b", 2, true));
        PlayerSession session = answered(first, false);
        CompletableFuture<SubmitResult> pending = new CompletableFuture<>();
        when(this.t.service.submit(any(), any())).thenReturn(pending);
        var ctx = this.t.context();
        button(ReviewScreen.create(this.t.ui, session), "Submit").onClick().accept(ctx);
        // Escape on the loading screen, then /surveys start second-one.
        PlayerSession next = this.t.start(second, false);
        Screen nextScreen = QuestionScreen.create(this.t.ui, next, null);
        ctx.open(nextScreen);

        pending.complete(new SubmitResult.Saved(1));

        assertEquals(next.token(), this.t.sessions.get(this.t.playerId).orElseThrow().token());
        assertSame(nextScreen, ctx.last(), "the thanks for the first survey must not cover the second");
        verify(this.t.rewards, times(1)).run(this.t.player, first);
    }

    @Test
    void submit_thatFailsAfterThePlayerStartedAnotherSurvey_leavesTheNewSurveyAlone() {
        SurveyDefinition first = open("first-one", single("a", 2, true));
        SurveyDefinition second = open("second-one", single("b", 2, true));
        PlayerSession session = answered(first, false);
        CompletableFuture<SubmitResult> pending = new CompletableFuture<>();
        when(this.t.service.submit(any(), any())).thenReturn(pending);
        var ctx = this.t.context();
        button(ReviewScreen.create(this.t.ui, session), "Submit").onClick().accept(ctx);
        PlayerSession next = this.t.start(second, false);
        Screen nextScreen = QuestionScreen.create(this.t.ui, next, null);
        ctx.open(nextScreen);

        pending.complete(new SubmitResult.AlreadyResponded());

        assertEquals(next.token(), this.t.sessions.get(this.t.playerId).orElseThrow().token());
        assertSame(nextScreen, ctx.last());
    }

    @Test
    void submit_alreadyResponded_showsMessageNoRewards() {
        SurveyDefinition s = open("dup-one", single("a", 2, true));
        PlayerSession session = answered(s, false);
        when(this.t.service.submit(any(), any()))
                .thenReturn(CompletableFuture.completedFuture(new SubmitResult.AlreadyResponded()));
        var ctx = this.t.context();
        button(ReviewScreen.create(this.t.ui, session), "Submit").onClick().accept(ctx);
        assertTrue(body(ctx.last()).contains("already completed"));
        verify(this.t.rewards, never()).run(any(), any());
    }

    @Test
    void submit_failure_allowsRetry() {
        SurveyDefinition s = open("fail-one", single("a", 2, true));
        PlayerSession session = answered(s, false);
        when(this.t.service.submit(any(), any()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("db down")));
        var ctx = this.t.context();
        button(ReviewScreen.create(this.t.ui, session), "Submit").onClick().accept(ctx);
        assertTrue(body(ctx.last()).contains("could not be saved"));
        assertFalse(session.submitting().get());
        verify(this.t.rewards, never()).run(any(), any());
    }

    @Test
    void submit_closedWhileSaving_showsNoLongerAvailableAndEndsTheSession() {
        SurveyDefinition s = open("shut-one", single("a", 2, true));
        PlayerSession session = answered(s, false);
        when(this.t.service.submit(any(), any()))
                .thenReturn(CompletableFuture.completedFuture(new SubmitResult.SurveyNotOpen()));
        var ctx = this.t.context();
        button(ReviewScreen.create(this.t.ui, session), "Submit").onClick().accept(ctx);
        assertTrue(body(ctx.last()).contains("no longer available"));
        assertTrue(this.t.sessions.get(this.t.playerId).isEmpty());
        verify(this.t.rewards, never()).run(any(), any());
    }

    @Test
    void submit_contentChanged_showsNoLongerAvailable() {
        SurveyDefinition s = open("chg-one", single("a", 2, true));
        PlayerSession session = answered(s, false);
        when(this.t.service.submit(any(), any()))
                .thenReturn(CompletableFuture.completedFuture(new SubmitResult.ContentChanged()));
        var ctx = this.t.context();
        button(ReviewScreen.create(this.t.ui, session), "Submit").onClick().accept(ctx);
        assertTrue(body(ctx.last()).contains("no longer available"));
        verify(this.t.rewards, never()).run(any(), any());
    }

    @Test
    void staleSubmit_afterGoingBackAndRevealingARequiredQuestion_savesNothing() {
        // The client keeps every button it was sent. Submit from an earlier review, replayed after
        // the player went back and changed an answer, must not save with the new question unanswered.
        Question why = new Question(
                "why", QuestionType.TEXT, "Why?", List.of(), true, 0, 0,
                "answer(agree) == \"yes\"");
        SurveyDefinition s = open("replay-one", yesNo("agree"), why);
        PlayerSession session = this.t.start(s, false);
        session.flow().answer(new Answer.Choice("no"));
        Screen review = ReviewScreen.create(this.t.ui, session);
        var ctx = this.t.context();
        button(review, "Back").onClick().accept(ctx);
        button(ctx.last(), "Yes").onClick().accept(ctx);
        assertEquals("why", session.flow().current().orElseThrow().key());

        button(review, "Submit").onClick().accept(ctx);

        verify(this.t.service, never()).submit(any(), any());
        verify(this.t.rewards, never()).run(any(), any());
        assertTrue(body(ctx.last()).contains("Why?"), body(ctx.last()));
    }

        private SurveyDefinition gated(String id) {
        return this.t.add(survey(id, SurveyStatus.OPEN, List.of(new Reward.MessageReward("hi")), single("a", 2, true))
                .withRequiresPermission(true));
    }

    @Test
    void start_ofAGatedSurveyWithoutItsPermission_isRefused() {
        // The list hides it, but the client may still hold an intro's Start from before the node was removed.
        SurveyDefinition s = gated("gate-one");
        var ctx = this.t.context();
        button(IntroScreen.create(this.t.ui, s, false, false), "Start").onClick().accept(ctx);
        assertTrue(body(ctx.last()).contains("no longer available"), body(ctx.last()));
        assertTrue(this.t.sessions.get(this.t.playerId).isEmpty());
    }

    @Test
    void start_withoutPollsterUse_isRefused() {
        SurveyDefinition s = open("use-one", single("a", 2, true));
        when(this.t.player.hasPermission("pollster.use")).thenReturn(false);
        var ctx = this.t.context();
        button(IntroScreen.create(this.t.ui, s, true, false), "Start").onClick().accept(ctx);
        assertTrue(body(ctx.last()).contains("no longer available"), body(ctx.last()));
        assertTrue(this.t.sessions.get(this.t.playerId).isEmpty());
    }

    @Test
    void submit_afterLosingTheSurveyPermission_savesNothing() {
        SurveyDefinition s = gated("gate-two");
        when(this.t.player.hasPermission("pollster.survey.gate-two")).thenReturn(true);
        PlayerSession session = answered(s, false);
        Screen review = ReviewScreen.create(this.t.ui, session);
        when(this.t.player.hasPermission("pollster.survey.gate-two")).thenReturn(false);
        var ctx = this.t.context();
        button(review, "Submit").onClick().accept(ctx);
        verify(this.t.service, never()).submit(any(), any());
        verify(this.t.rewards, never()).run(any(), any());
        assertTrue(body(ctx.last()).contains("no longer available"), body(ctx.last()));
    }

    @Test
    void previewOfAGatedSurvey_needsNoSurveyPermission() {
        SurveyDefinition s = gated("gate-three");
        var ctx = this.t.context();
        button(IntroScreen.create(this.t.ui, s, false, true), "Start").onClick().accept(ctx);
        assertTrue(this.t.sessions.get(this.t.playerId).orElseThrow().preview());
    }

    @Test
    void anAnswerOverTheLimit_comesBackInADialogPaperCanBuild() {
        SurveyDefinition s = open("long-one", text("t", true));
        PlayerSession session = this.t.start(s, false);
        var ctx = this.t.context();
        ctx.texts.put(QuestionScreen.TEXT_KEY, "x".repeat(300));
        button(QuestionScreen.create(this.t.ui, session, null), "Next").onClick().accept(ctx);
        assertTrue(body(ctx.last()).contains("255"), body(ctx.last()));
        for (var input : ctx.last().inputs()) {
            if (input instanceof Input.TextInput text) {
                assertTrue(text.initial().length() <= text.maxLength(), "initial longer than its maximum");
            }
        }
    }

    @Test
    void staleButton_afterSessionReplaced_showsNoLongerAvailable() {
        SurveyDefinition s = open("stale-one", single("a", 2, true), single("b", 2, true));
        PlayerSession old = this.t.start(s, false);
        Screen oldScreen = QuestionScreen.create(this.t.ui, old, null);
        PlayerSession replacement = this.t.start(s, false);
        var ctx = this.t.context();
        button(oldScreen, "Option 0").onClick().accept(ctx);
        assertTrue(body(ctx.last()).contains("no longer available"));
        assertTrue(old.flow().answers().isEmpty());
        assertTrue(replacement.flow().answers().isEmpty());
    }

    @Test
    void staleButton_afterSurveyClosed_showsNoLongerAvailable() {
        SurveyDefinition s = open("closed-one", single("a", 2, true));
        PlayerSession session = this.t.start(s, false);
        Screen screen = QuestionScreen.create(this.t.ui, session, null);
        this.t.surveys.put(s.id(), s.withStatus(SurveyStatus.CLOSED));
        var ctx = this.t.context();
        button(screen, "Option 0").onClick().accept(ctx);
        assertTrue(body(ctx.last()).contains("no longer available"));
        assertTrue(session.flow().answers().isEmpty());
    }

    @Test
    void staleButton_afterLockChanged_showsNoLongerAvailable() {
        SurveyDefinition s = open("lock-one", single("a", 2, true));
        PlayerSession session = this.t.start(s, false);
        Screen screen = QuestionScreen.create(this.t.ui, session, null);
        when(this.t.service.lock("lock-one")).thenReturn(SurveyService.SurveyLock.CONTENT_CHANGED);
        var ctx = this.t.context();
        button(screen, "Option 0").onClick().accept(ctx);
        assertTrue(body(ctx.last()).contains("no longer available"));
    }

    @Test
    void staleButton_afterSessionEnded_showsNoLongerAvailable() {
        SurveyDefinition s = open("ended-one", single("a", 2, true));
        PlayerSession session = this.t.start(s, false);
        Screen screen = QuestionScreen.create(this.t.ui, session, null);
        this.t.sessions.endAllFor("ended-one");
        var ctx = this.t.context();
        button(screen, "Option 0").onClick().accept(ctx);
        assertTrue(body(ctx.last()).contains("no longer available"));
    }

    @Test
    void staleButton_afterSurveyDeleted_showsNoLongerAvailable() {
        SurveyDefinition s = open("gone-one", single("a", 2, true));
        PlayerSession session = answered(s, false);
        Screen review = ReviewScreen.create(this.t.ui, session);
        this.t.surveys.remove("gone-one");
        var ctx = this.t.context();
        button(review, "Submit").onClick().accept(ctx);
        assertTrue(body(ctx.last()).contains("no longer available"));
        verify(this.t.service, never()).submit(any(), any());
    }

    @Test
    void preview_submitSavesNothing() {
        SurveyDefinition s = this.t.add(survey("pre-one", SurveyStatus.DRAFT,
                List.of(new Reward.MessageReward("hi")), single("a", 2, true)));
        PlayerSession session = answered(s, true);
        var ctx = this.t.context();
        button(ReviewScreen.create(this.t.ui, session), "Submit").onClick().accept(ctx);
        verify(this.t.service, never()).submit(any(), any());
        verify(this.t.rewards, never()).run(any(), any());
        assertTrue(body(ctx.last()).contains("This was a preview"));
        assertTrue(plain(ctx.last().title()).contains("PREVIEW"));
    }

    @Test
    void submitEvent_cancelled_doesNotSave() {
        SurveyDefinition s = open("evt-one", single("a", 2, true));
        PlayerSession session = answered(s, false);
        this.t.cancelEvents = true;
        var ctx = this.t.context();
        button(ReviewScreen.create(this.t.ui, session), "Submit").onClick().accept(ctx);
        verify(this.t.service, never()).submit(any(), any());
        verify(this.t.rewards, never()).run(any(), any());
        assertFalse(session.submitting().get());
    }

    @Test
    void review_cancelEndsSessionWithoutSaving() {
        SurveyDefinition s = open("can-one", single("a", 2, true));
        PlayerSession session = answered(s, false);
        var ctx = this.t.context();
        button(ReviewScreen.create(this.t.ui, session), "Cancel").onClick().accept(ctx);
        assertTrue(ctx.closed);
        assertTrue(this.t.sessions.get(this.t.playerId).isEmpty());
        verify(this.t.service, never()).submit(any(), any());
    }

    @Test
    void review_cancelReplayedWhileSaving_stillCountsTheSavedResponseOnce() {
        SurveyDefinition s = open("can-two", single("a", 2, true));
        PlayerSession session = answered(s, false);
        CompletableFuture<SubmitResult> pending = new CompletableFuture<>();
        when(this.t.service.submit(any(), any())).thenReturn(pending);
        var ctx = this.t.context();
        Screen review = ReviewScreen.create(this.t.ui, session);
        button(review, "Submit").onClick().accept(ctx);
        // Paper keeps the review's buttons alive, so Cancel can still arrive while the save runs.
        button(review, "Cancel").onClick().accept(ctx);

        pending.complete(new SubmitResult.Saved(3));

        assertTrue(this.t.sessions.get(this.t.playerId).isEmpty());
        verify(this.t.service, times(1)).submit(any(), any());
        verify(this.t.rewards, times(1)).run(this.t.player, s);
        assertTrue(body(ctx.last()).contains("Thank you"), body(ctx.last()));
    }

    // --- configurable words ------------------------------------------------------------------

    @Test
    void words_comeFromMessages() {
        String[][] overrides = {
                {"survey.button.start", "Begin"}, {"survey.button.not-now", "Later"},
                {"survey.button.close", "Shut"}, {"survey.button.answer-yes", "Ja"},
                {"survey.button.answer-no", "Nein"}, {"survey.button.next", "Onward"},
                {"survey.button.back", "Return"}, {"survey.button.skip", "Pass"},
                {"survey.button.submit", "Send"}, {"survey.button.cancel", "Abort"},
                {"survey.list-title", "Polls"}, {"survey.list-state.completed", " - Done"},
                {"survey.list-state.in-progress", " - Going"}, {"survey.list-state.new", " - Fresh"},
                {"survey.text-answer-label", "Type here"}};
        for (String[] o : overrides) {
            this.t.messages.setMessage(o[0], o[1]);
        }
        SurveyDefinition s = open("word-one", yesNo("a"), text("b", false), single("c", 2, false));
        assertEquals(List.of("Begin", "Later", "Shut"), labels(IntroScreen.create(this.t.ui, s, true)));

        PlayerSession session = this.t.start(s, false);
        assertEquals(List.of("Ja", "Nein"), labels(QuestionScreen.create(this.t.ui, session, null)));
        session.flow().answer(new Answer.Choice("yes"));
        Screen textScreen = QuestionScreen.create(this.t.ui, session, null);
        assertEquals(List.of("Onward", "Return", "Pass"), labels(textScreen));
        assertEquals("Type here", plain(((Input.TextInput) textScreen.inputs().get(0)).label()));
        session.flow().skip();
        session.flow().skip();
        assertEquals(List.of("Send", "Return", "Abort"), labels(ReviewScreen.create(this.t.ui, session)));
        assertTrue(labels(ThanksScreen.create(this.t.ui, s)).contains("Shut"));

        SurveyDefinition other = open("word-two", single("q", 2, true));
        SurveyDefinition third = open("word-six", single("q", 2, true));
        Screen list = SurveyListScreen.create(this.t.ui, this.t.player, List.of(s, other, third),
                Set.of("word-one"), Set.of("word-two"));
        assertEquals("Polls", plain(list.title()));
        assertEquals(List.of("Survey word-one - Done", "Survey word-two - Going", "Survey word-six - Fresh", "Shut"),
                labels(list));
    }
}
