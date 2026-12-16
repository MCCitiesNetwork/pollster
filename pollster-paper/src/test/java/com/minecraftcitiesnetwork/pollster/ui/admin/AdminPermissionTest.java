package com.minecraftcitiesnetwork.pollster.ui.admin;

import com.minecraftcitiesnetwork.pollster.Permissions;
import com.minecraftcitiesnetwork.pollster.SurveyService;
import com.minecraftcitiesnetwork.pollster.api.model.Reward;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyStatus;
import com.minecraftcitiesnetwork.pollster.config.BundledMessages;
import com.minecraftcitiesnetwork.pollster.config.MessageKeys;
import com.minecraftcitiesnetwork.pollster.config.Messages;
import com.minecraftcitiesnetwork.pollster.publish.ReportPublisher;
import com.minecraftcitiesnetwork.pollster.ui.Button;
import com.minecraftcitiesnetwork.pollster.ui.DialogRenderer;
import com.minecraftcitiesnetwork.pollster.ui.FakeScreenContext;
import com.minecraftcitiesnetwork.pollster.ui.Screen;
import com.minecraftcitiesnetwork.pollster.ui.Style;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.minecraftcitiesnetwork.pollster.ui.admin.AdminFixture.button;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;

/**
 * Paper keeps a dialog's buttons alive for minutes and does not tie them to the dialog's state, so
 * every admin button re-checks its permission when clicked. A player demoted while a dialog is open,
 * or who reached a screen through another node, must not be able to change anything.
 */
class AdminPermissionTest {

    @TempDir
    Path dir;

    private static SurveyDefinition full(AdminFixture f, String id, SurveyStatus status) {
        SurveyDefinition s = new SurveyDefinition(id, "Name", "Desc", status, false, false, false,
                List.of(new Reward.MessageReward("thanks")),
                List.of(AdminFixture.single("pick", "a", "b"), AdminFixture.text("why", null)));
        f.save(s);
        return s;
    }

    /** Every editor screen a staff member can have open, for a survey in each status. */
    private static List<Screen> editorScreens(AdminFixture f) {
        List<Screen> screens = new ArrayList<>();
        screens.add(AdminListScreen.create(f.ui, 0, Map.of()));
        for (SurveyStatus status : SurveyStatus.values()) {
            SurveyDefinition s = full(f, "poll-" + status.name().toLowerCase(), status);
            screens.add(HubScreen.create(f.ui, s, SurveyService.SurveyLock.OK, 0));
            screens.add(HubScreen.create(f.ui, s, SurveyService.SurveyLock.OK, 5));
            screens.add(QuestionListScreen.create(f.ui, s));
            screens.add(QuestionEditScreen.create(f.ui, s, s.questions().get(0), null));
            screens.add(OptionListScreen.create(f.ui, s, s.questions().get(0).key(), s.questions().get(0), null));
            screens.add(RewardsScreen.create(f.ui, s));
            screens.add(RewardsScreen.add(f.ui, s));
        }
        CreateWizard.Draft draft = new CreateWizard.Draft("poll-new", "New", "d", false, false, false);
        screens.add(CreateWizard.basics(f.ui, draft, null));
        screens.add(CreateWizard.settings(f.ui, draft));
        screens.add(CreateWizard.confirm(f.ui, draft));
        return screens;
    }

    private static FakeScreenContext filledContext(AdminFixture f) {
        // Inputs filled as a client would send them, so a button that saves has something to save.
        FakeScreenContext ctx = f.context();
        ctx.text("survey_id", "poll-forged").text("name", "Forged").text("description", "x")
                .text("text", "Forged?").text("key", "forged").text("label", "Forged").text("type", "message")
                .text("value", "op {player}").text("options", "x\ny");
        return ctx;
    }

    @Test
    void everyEditorButtonDoesNothingForAPlayerWithoutTheEditorPermission() {
        AdminFixture f = new AdminFixture(this.dir);
        List<Screen> screens = editorScreens(f);
        Mockito.clearInvocations(f.service);
        Mockito.when(f.player.hasPermission(anyString())).thenReturn(false);

        int clicked = 0;
        for (Screen screen : screens) {
            for (Button b : screen.buttons()) {
                FakeScreenContext ctx = filledContext(f);
                Mockito.clearInvocations(f.player);
                b.onClick().accept(ctx);
                clicked++;
                String which = AdminFixture.plain(screen.title()) + " / " + AdminFixture.plain(b.label());
                assertEquals(List.of(), ctx.opened, which + " opened a screen");
                Mockito.verify(f.player, Mockito.description(which + " left the dialog open")).closeDialog();
            }
        }
        assertTrue(clicked > 40, "the sweep clicked only " + clicked + " buttons");
        Mockito.verify(f.service, Mockito.never()).save(any());
        Mockito.verify(f.service, Mockito.never()).create(any());
        Mockito.verify(f.service, Mockito.never()).open(anyString());
        Mockito.verify(f.service, Mockito.never()).close(anyString());
        Mockito.verify(f.service, Mockito.never()).reopen(anyString());
        Mockito.verify(f.service, Mockito.never()).delete(anyString());
        Mockito.verify(f.service, Mockito.never()).duplicate(anyString(), anyString());
        assertEquals(List.of(), f.previews);
        assertEquals(List.of(), f.reports);
    }

    @Test
    void aDeleteConfirmedAfterLosingThePermissionDeletesNothing() {
        AdminFixture f = new AdminFixture(this.dir);
        SurveyDefinition s = full(f, "poll-doomed", SurveyStatus.DRAFT);
        FakeScreenContext ctx = f.context();
        ctx.open(HubScreen.create(f.ui, s, SurveyService.SurveyLock.OK, 0));
        button(ctx.last(), "Delete").onClick().accept(ctx);
        Screen confirm = ctx.last();

        Mockito.when(f.player.hasPermission(Permissions.ADMIN)).thenReturn(false);
        button(confirm, "Confirm").onClick().accept(ctx);

        Mockito.verify(f.service, Mockito.never()).delete(anyString());
        assertTrue(f.store.get("poll-doomed").isPresent());
    }

    private static final String HUB = "hub";
    private static final Component DENIED = Component.text("denied");

    private record ReportRig(ReportScreen.Deps deps, ReportPublisher publisher, List<String> backs) {
    }

    private static ReportRig reportRig() {
        ReportPublisher publisher = Mockito.mock(ReportPublisher.class);
        List<String> backs = new ArrayList<>();
        // Back opens a stand-in for the hub, which declares the editor permission as the real one does.
        ReportScreen.Deps deps = new ReportScreen.Deps(new Style(BundledMessages.load()), null, null, publisher,
                (ctx, id) -> {
                    backs.add(id);
                    ctx.open(Screen.builder(Component.text(HUB)).requiring(new Screen.Requirement(Permissions.ADMIN, () -> DENIED)).build());
                });
        return new ReportRig(deps, publisher, backs);
    }

    @Test
    void reportBackDoesNotOpenTheEditorForAPlayerWithOnlyTheReportPermission() {
        // /pollster report needs only pollster.admin.report. Its Back button led to the editor, where a
        // command reward runs any console command: the report node must not reach it.
        ReportRig rig = reportRig();
        FakeScreenContext ctx = new FakeScreenContext(Mockito.mock(Player.class));
        Mockito.when(ctx.player.hasPermission(Permissions.ADMIN_REPORT)).thenReturn(true);

        ctx.open(ReportScreen.create(rig.deps(), AdminFixture.report(false, 1, "because")));
        button(ctx.last(), "Back").onClick().accept(ctx);

        assertEquals(List.of(), ctx.opened.stream().map(sc -> AdminFixture.plain(sc.title())).filter(HUB::equals).toList());
        assertTrue(ctx.closed);
        Mockito.verify(ctx.player).sendMessage(DENIED);
    }

    @Test
    void theReportOpenerRefusesAPlayerWithoutTheReportPermissionBeforeFetchingAnything() {
        // Every way to a report (command, hub button) goes through the opener, so it checks first:
        // no report queries run for a player who would only be refused the finished screen.
        DialogRenderer renderer = Mockito.mock(DialogRenderer.class);
        SurveyService service = Mockito.mock(SurveyService.class);
        Player player = Mockito.mock(Player.class);
        Messages messages = BundledMessages.load();
        ReportScreen.Deps deps = new ReportScreen.Deps(new Style(messages), renderer, service, null, (ctx, id) -> { });

        ReportScreen.opener(deps).open(player, "poll");

        Mockito.verify(service, Mockito.never()).report(anyString());
        Mockito.verify(renderer, Mockito.never()).show(any(), any());
        Mockito.verify(player).sendMessage(messages.messageFor(MessageKeys.ERRORS_NO_PERMISSION));
    }

    @Test
    void reportBackOpensTheEditorForStaffWithBothPermissions() {
        ReportRig rig = reportRig();
        FakeScreenContext ctx = new FakeScreenContext(Mockito.mock(Player.class));
        Mockito.when(ctx.player.hasPermission(anyString())).thenReturn(true);

        ctx.open(ReportScreen.create(rig.deps(), AdminFixture.report(false, 1, "because")));
        button(ctx.last(), "Back").onClick().accept(ctx);

        assertEquals(List.of("poll"), rig.backs());
        assertEquals(HUB, AdminFixture.plain(ctx.last().title()));
    }

    @Test
    void reportButtonsDoNothingForAPlayerWhoLostTheReportPermission() {
        ReportRig rig = reportRig();
        List<Screen> screens = List.of(ReportScreen.create(rig.deps(), AdminFixture.report(false, 1, "because")),
                TextAnswersScreen.create(rig.deps(), AdminFixture.report(false, 1, "because"), "why", 0));
        for (Screen screen : screens) {
            for (Button b : screen.buttons()) {
                FakeScreenContext ctx = new FakeScreenContext(Mockito.mock(Player.class));
                Mockito.when(ctx.player.hasPermission(Permissions.ADMIN)).thenReturn(true);
                b.onClick().accept(ctx);
                assertEquals(List.of(), ctx.opened, AdminFixture.plain(b.label()) + " opened a screen");
                Mockito.verify(ctx.player).closeDialog();
            }
        }
        Mockito.verify(rig.publisher(), Mockito.never()).publish(any(CommandSender.class), anyString());
        Mockito.verify(rig.publisher(), Mockito.never()).export(any(CommandSender.class), anyString());
        assertEquals(List.of(), rig.backs());
    }
}
