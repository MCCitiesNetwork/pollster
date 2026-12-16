package com.minecraftcitiesnetwork.pollster.ui.admin;

import com.minecraftcitiesnetwork.pollster.SurveyInvalidException;
import com.minecraftcitiesnetwork.pollster.SurveyLifecycleException;
import com.minecraftcitiesnetwork.pollster.SurveyService;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyStatus;
import com.minecraftcitiesnetwork.pollster.api.validation.ValidationProblem;
import com.minecraftcitiesnetwork.pollster.api.validation.ValidationProblem.Code;
import com.minecraftcitiesnetwork.pollster.ui.FakeScreenContext;
import com.minecraftcitiesnetwork.pollster.ui.Screen;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static com.minecraftcitiesnetwork.pollster.ui.admin.AdminFixture.button;
import static com.minecraftcitiesnetwork.pollster.ui.admin.AdminFixture.hasButton;
import static com.minecraftcitiesnetwork.pollster.ui.admin.AdminFixture.plain;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HubScreenTest {

    @TempDir
    Path dir;

    private Screen hub(AdminFixture f, SurveyDefinition s, int responses) {
        return HubScreen.create(f.ui, s, SurveyService.SurveyLock.OK, responses);
    }

    private SurveyDefinition valid(AdminFixture f, String id, SurveyStatus status) {
        return f.survey(id, status, AdminFixture.single("pick", "a", "b"));
    }

    @Test
    void hub_titleNeverShowsHalfATag() {
        // Cutting the raw name at 40 characters would land inside the second tag.
        AdminFixture f = new AdminFixture(this.dir);
        SurveyDefinition base = valid(f, "poll-one", SurveyStatus.DRAFT);
        String fits = "<gold>Spring and summer town hall <gradient:aqua:blue>vote";
        String tooLong = fits + " for every district of the city";

        String shortTitle = plain(hub(f, base.withName(fits), 0).title());
        String longTitle = plain(hub(f, base.withName(tooLong), 0).title());

        assertTrue(shortTitle.contains("Spring and summer town hall vote"), shortTitle);
        assertTrue(longTitle.contains("Spring and summer town hall vote"), longTitle);
        assertFalse(shortTitle.contains("<") || longTitle.contains("<"), shortTitle + " / " + longTitle);
    }

    @Test
    void hub_nameAndDescriptionButtonsShowWordsNotTags() {
        AdminFixture f = new AdminFixture(this.dir);
        SurveyDefinition base = valid(f, "poll-one", SurveyStatus.DRAFT);
        SurveyDefinition tagged = base.withName("<red>Town</red> vote").withDescription("<bold>Have</bold> your say");
        Screen s = hub(f, tagged, 0);
        String name = plain(button(s, "Name").label());
        String description = plain(button(s, "Description").label());

        assertTrue(name.contains("Town vote"), name);
        assertTrue(description.contains("Have your say"), description);
        assertFalse(name.contains("<") || description.contains("<"), name + " / " + description);
    }

    @Test
    void hub_draftShowsOpenAction() {
        AdminFixture f = new AdminFixture(this.dir);
        Screen s = hub(f, valid(f, "poll-one", SurveyStatus.DRAFT), 0);
        assertTrue(hasButton(s, "Open survey"));
        assertFalse(hasButton(s, "Close survey"));
    }

    @Test
    void hub_openShowsCloseAction() {
        AdminFixture f = new AdminFixture(this.dir);
        Screen s = hub(f, valid(f, "poll-one", SurveyStatus.OPEN), 0);
        assertTrue(hasButton(s, "Close survey"));
    }

    @Test
    void hub_closedShowsReopen() {
        AdminFixture f = new AdminFixture(this.dir);
        Screen s = hub(f, valid(f, "poll-one", SurveyStatus.CLOSED), 0);
        assertTrue(hasButton(s, "Reopen"));
    }

    @Test
    void hub_bodyListsValues() {
        AdminFixture f = new AdminFixture(this.dir);
        Screen s = hub(f, valid(f, "poll-one", SurveyStatus.DRAFT), 3);
        String body = plain(s);
        assertTrue(body.contains("Status: DRAFT"), body);
        assertTrue(body.contains("Responses: 3"), body);
        assertTrue(body.contains("Questions: 1"), body);
    }

    @Test
    void hub_openConfirmWarnsQuestionsLock() {
        AdminFixture f = new AdminFixture(this.dir);
        FakeScreenContext ctx = f.context();
        button(hub(f, valid(f, "poll-one", SurveyStatus.DRAFT), 0), "Open survey").onClick().accept(ctx);
        assertTrue(plain(ctx.last()).contains("Opening locks the questions."), plain(ctx.last()));
        button(ctx.last(), "Confirm").onClick().accept(ctx);
        assertEquals(SurveyStatus.OPEN, f.store.get("poll-one").orElseThrow().status());
    }

    @Test
    void hub_openingInvalidSurveyShowsProblems() {
        AdminFixture f = new AdminFixture(this.dir);
        // A choice question with a single option fails validation.
        SurveyDefinition good = f.survey("poll-bad", SurveyStatus.DRAFT, AdminFixture.single("pick", "a", "b"));
        SurveyDefinition broken = good.withQuestions(List.of(AdminFixture.single("pick", "a")));
        // A file edited by hand can hold what the editor would refuse; the service hands it back as is.
        Mockito.when(f.service.survey("poll-bad")).thenReturn(Optional.of(broken));
        FakeScreenContext ctx = f.context();
        button(hub(f, broken, 0), "Open survey").onClick().accept(ctx);
        assertTrue(plain(ctx.last()).contains("options"), plain(ctx.last()));
        assertEquals(SurveyStatus.DRAFT, f.store.get("poll-bad").orElseThrow().status());
    }

    @Test
    void hub_openingEmptySurveyShowsProblem() {
        AdminFixture f = new AdminFixture(this.dir);
        FakeScreenContext ctx = f.context();
        button(hub(f, f.survey("poll-empty", SurveyStatus.DRAFT), 0), "Open survey").onClick().accept(ctx);
        assertTrue(plain(ctx.last()).contains("at least one question"), plain(ctx.last()));
    }

    @Test
    void hub_anonymousToggleOnlyInDraft() {
        AdminFixture f = new AdminFixture(this.dir);
        FakeScreenContext ctx = f.context();
        button(hub(f, valid(f, "poll-open", SurveyStatus.OPEN), 0), "Anonymous").onClick().accept(ctx);
        assertTrue(plain(ctx.last()).contains("Anonymous is draft only."), plain(ctx.last()));
        assertFalse(f.store.get("poll-open").orElseThrow().anonymous());

        FakeScreenContext draftCtx = f.context();
        button(hub(f, valid(f, "poll-draft", SurveyStatus.DRAFT), 0), "Anonymous").onClick().accept(draftCtx);
        assertTrue(f.store.get("poll-draft").orElseThrow().anonymous());
    }

    @Test
    void hub_aClosedSurveyRefusesEveryChangeAndKeepsItsFile() {
        AdminFixture f = new AdminFixture(this.dir);
        SurveyDefinition closed = valid(f, "poll-closed", SurveyStatus.CLOSED);
        for (String field : List.of("Name", "Description", "Featured", "Requires permission")) {
            FakeScreenContext ctx = f.context();
            button(hub(f, closed, 0), field).onClick().accept(ctx);
            assertTrue(plain(ctx.last()).contains("Read only."), field + ": " + plain(ctx.last()));
        }
        // Anonymity keeps its own reason: it only ever changes in a draft.
        FakeScreenContext ctx = f.context();
        button(hub(f, closed, 0), "Anonymous").onClick().accept(ctx);
        assertTrue(plain(ctx.last()).contains("Anonymous is draft only."), plain(ctx.last()));
        assertEquals(closed, f.store.get("poll-closed").orElseThrow());
    }

    @Test
    void hub_featuredToggleWorksWhileOpen() {
        AdminFixture f = new AdminFixture(this.dir);
        FakeScreenContext ctx = f.context();
        button(hub(f, valid(f, "poll-open", SurveyStatus.OPEN), 0), "Featured").onClick().accept(ctx);
        assertTrue(f.store.get("poll-open").orElseThrow().featured());
    }

    @Test
    void hub_nameEditSavesLiteralText() {
        AdminFixture f = new AdminFixture(this.dir);
        FakeScreenContext ctx = f.context();
        button(hub(f, valid(f, "poll-one", SurveyStatus.DRAFT), 0), "Name").onClick().accept(ctx);
        ctx.text("value", "<red>Hot");
        button(ctx.last(), "Save").onClick().accept(ctx);
        assertEquals("<red>Hot", f.store.get("poll-one").orElseThrow().name());
    }

    @Test
    void hub_deleteWithResponsesNeedsTwoConfirms() {
        AdminFixture f = new AdminFixture(this.dir);
        FakeScreenContext ctx = f.context();
        f.counts.put("poll-one", 5);
        button(hub(f, valid(f, "poll-one", SurveyStatus.OPEN), 5), "Delete").onClick().accept(ctx);
        button(ctx.last(), "Confirm").onClick().accept(ctx);
        assertTrue(f.store.exists("poll-one"), "still there after one confirm");
        button(ctx.last(), "Confirm").onClick().accept(ctx);
        assertFalse(f.store.exists("poll-one"));
    }

    @Test
    void hub_deleteCountsResponsesWhenClicked_notWhenTheHubWasOpened() {
        AdminFixture f = new AdminFixture(this.dir);
        FakeScreenContext ctx = f.context();
        Screen stale = hub(f, valid(f, "poll-one", SurveyStatus.OPEN), 0);
        f.counts.put("poll-one", 3);

        button(stale, "Delete").onClick().accept(ctx);
        button(ctx.last(), "Confirm").onClick().accept(ctx);

        assertTrue(f.store.exists("poll-one"), "three responses arrived, so a second confirm is owed");
        button(ctx.last(), "Confirm").onClick().accept(ctx);
        assertFalse(f.store.exists("poll-one"));
    }

    @Test
    void hub_deleteOfASurveyThatIsAlreadyGoneLeavesNothingBehind() {
        AdminFixture f = new AdminFixture(this.dir);
        FakeScreenContext ctx = f.context();
        Screen hub = hub(f, valid(f, "poll-one", SurveyStatus.DRAFT), 0);
        button(hub, "Delete").onClick().accept(ctx);
        Screen confirm = ctx.last();
        button(confirm, "Confirm").onClick().accept(ctx);

        // A replayed click on the same confirm: the survey is already gone.
        Assertions.assertDoesNotThrow(() -> button(confirm, "Confirm").onClick().accept(ctx));
        assertFalse(f.store.exists("poll-one"));
    }

    @Test
    void hub_deleteDraftNeedsOne() {
        AdminFixture f = new AdminFixture(this.dir);
        FakeScreenContext ctx = f.context();
        button(hub(f, valid(f, "poll-one", SurveyStatus.DRAFT), 0), "Delete").onClick().accept(ctx);
        button(ctx.last(), "Confirm").onClick().accept(ctx);
        assertFalse(f.store.exists("poll-one"));
    }

    @Test
    void hub_duplicateAsksForIdAndCreatesDraft() {
        AdminFixture f = new AdminFixture(this.dir);
        FakeScreenContext ctx = f.context();
        button(hub(f, valid(f, "poll-open", SurveyStatus.OPEN), 0), "Duplicate").onClick().accept(ctx);
        assertTrue(ctx.last().inputs().stream().anyMatch(i -> i.key().equals("survey_id")));
        ctx.text("survey_id", "poll-copy");
        button(ctx.last(), "Create").onClick().accept(ctx);
        SurveyDefinition copy = f.store.get("poll-copy").orElseThrow();
        assertEquals(SurveyStatus.DRAFT, copy.status());
        assertEquals(1, copy.questions().size());
    }

    @Test
    void hub_duplicateRejectsExistingId() {
        AdminFixture f = new AdminFixture(this.dir);
        FakeScreenContext ctx = f.context();
        button(hub(f, valid(f, "poll-open", SurveyStatus.OPEN), 0), "Duplicate").onClick().accept(ctx);
        ctx.text("survey_id", "poll-open");
        button(ctx.last(), "Create").onClick().accept(ctx);
        assertTrue(plain(ctx.last()).contains("already exists"), plain(ctx.last()));
    }

    /** The service decides whether an id is free: one taken after the dialog opened is refused in the dialog, in configured words. */
    @Test
    void hub_duplicate_anIdTakenMeanwhile_reopensTheDialogWithTheServicesReason() {
        AdminFixture f = new AdminFixture(this.dir);
        FakeScreenContext ctx = f.context();
        button(hub(f, valid(f, "poll-open", SurveyStatus.OPEN), 0), "Duplicate").onClick().accept(ctx);
        Mockito.when(f.service.duplicate("poll-open", "poll-race")).thenReturn(CompletableFuture.failedFuture(
                new SurveyInvalidException(List.of(new ValidationProblem(null, Code.SURVEY_ID_TAKEN,
                        Map.of("id", "poll-race"))))));
        ctx.text("survey_id", "poll-race");
        button(ctx.last(), "Create").onClick().accept(ctx);
        assertTrue(ctx.last().inputs().stream().anyMatch(i -> i.key().equals("survey_id")), plain(ctx.last()));
        assertTrue(plain(ctx.last()).contains("A survey with the id poll-race already exists."), plain(ctx.last()));
    }

    @Test
    void hub_closeClosesTheSurvey() {
        AdminFixture f = new AdminFixture(this.dir);
        FakeScreenContext ctx = f.context();
        button(hub(f, valid(f, "poll-open", SurveyStatus.OPEN), 0), "Close survey").onClick().accept(ctx);
        assertEquals(SurveyStatus.CLOSED, f.store.get("poll-open").orElseThrow().status());
    }

    @Test
    void hub_previewAndReportDelegate() {
        AdminFixture f = new AdminFixture(this.dir);
        FakeScreenContext ctx = f.context();
        Mockito.when(f.player.hasPermission("pollster.admin.report")).thenReturn(true);
        Screen s = hub(f, valid(f, "poll-one", SurveyStatus.DRAFT), 0);
        button(s, "Preview").onClick().accept(ctx);
        button(s, "Report").onClick().accept(ctx);
        assertEquals(List.of("poll-one"), f.previews);
        assertEquals(List.of("poll-one"), f.reports);
    }

    @Test
    void hub_lifecycleFailureShowsMessageNotException() {
        AdminFixture f = new AdminFixture(this.dir);
        f.messages.setMessage("editor.status-changed", "Status moved on.");
        Mockito.doReturn(CompletableFuture
                .failedFuture(new CompletionException(new SurveyLifecycleException(
                        SurveyLifecycleException.Reason.STATUS_CHANGED, "Survey 'poll-open' is closed, not open."))))
                .when(f.service).close("poll-open");
        FakeScreenContext ctx = f.context();
        button(hub(f, valid(f, "poll-open", SurveyStatus.OPEN), 0), "Close survey").onClick().accept(ctx);
        String shown = plain(ctx.last());
        assertTrue(shown.contains("Status moved on."), shown);
        assertFalse(shown.contains("not open"), shown);
    }

    @Test
    void hub_lifecycleFailureWrappedTwiceStillShowsMessage() {
        AdminFixture f = new AdminFixture(this.dir);
        f.messages.setMessage("editor.status-changed", "Status moved on.");
        Mockito.doReturn(CompletableFuture
                .failedFuture(new CompletionException(new CompletionException(
                        new SurveyLifecycleException(SurveyLifecycleException.Reason.STATUS_CHANGED,
                                "Survey 'poll-open' is closed, not open.")))))
                .when(f.service).close("poll-open");
        FakeScreenContext ctx = f.context();
        button(hub(f, valid(f, "poll-open", SurveyStatus.OPEN), 0), "Close survey").onClick().accept(ctx);
        String shown = plain(ctx.last());
        assertTrue(shown.contains("Status moved on."), shown);
        assertFalse(shown.contains("CompletionException"), shown);
    }

    @Test
    void hub_lifecycleFailureOnTextEditShowsMessage() {
        AdminFixture f = new AdminFixture(this.dir);
        Mockito.doReturn(CompletableFuture.failedFuture(new SurveyLifecycleException(
                        SurveyLifecycleException.Reason.CLOSED, "cannot change status by saving")))
                .when(f.service).save(ArgumentMatchers.any());
        FakeScreenContext ctx = f.context();
        button(hub(f, valid(f, "poll-one", SurveyStatus.OPEN), 0), "Name").onClick().accept(ctx);
        ctx.text("value", "New name");
        button(ctx.last(), "Save").onClick().accept(ctx);
        String shown = plain(ctx.last());
        assertTrue(shown.contains("Read only."), shown);
        assertFalse(shown.contains("cannot change status"), shown);
    }

    private static String markup(Component c) {
        return MiniMessage.miniMessage().serialize(c);
    }

    @Test
    void hub_closedEditButtonsLookInactive() {
        AdminFixture f = new AdminFixture(this.dir);
        Screen closed = hub(f, valid(f, "poll-closed", SurveyStatus.CLOSED), 0);
        for (String field : List.of("Name", "Description", "Questions", "Rewards", "Anonymous", "Featured",
                "Requires permission")) {
            String label = markup(button(closed, field).label());
            assertFalse(label.contains("yellow"), field + ": " + label);
            assertTrue(label.startsWith("<gray>"), field + ": " + label);
        }
        Screen draft = hub(f, valid(f, "poll-draft", SurveyStatus.DRAFT), 0);
        assertTrue(markup(button(draft, "Name").label()).contains("yellow"));
    }

    @Test
    void hub_aNameOfOnlyInvisibleCharactersIsRefusedByTheSave() {
        AdminFixture f = new AdminFixture(this.dir);
        FakeScreenContext ctx = f.context();
        button(hub(f, valid(f, "poll-one", SurveyStatus.DRAFT), 0), "Name").onClick().accept(ctx);
        ctx.text("value", "\u00A0\u200B");
        button(ctx.last(), "Save").onClick().accept(ctx);
        assertTrue(plain(ctx.last()).contains("Survey name is required."), plain(ctx.last()));
        assertEquals("Name of poll-one", f.store.get("poll-one").orElseThrow().name());
    }
}
