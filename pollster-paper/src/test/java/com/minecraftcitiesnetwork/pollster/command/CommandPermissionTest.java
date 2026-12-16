package com.minecraftcitiesnetwork.pollster.command;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.pollster.Permissions;
import com.minecraftcitiesnetwork.pollster.SurveyService;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyStatus;
import com.minecraftcitiesnetwork.pollster.config.BundledMessages;
import com.minecraftcitiesnetwork.pollster.config.MessageKeys;
import com.minecraftcitiesnetwork.pollster.config.Messages;
import com.minecraftcitiesnetwork.pollster.publish.ReportPublisher;
import com.minecraftcitiesnetwork.pollster.store.LoadReport;
import com.minecraftcitiesnetwork.pollster.ui.DialogRenderer;
import com.minecraftcitiesnetwork.pollster.ui.admin.AdminUi;
import com.minecraftcitiesnetwork.pollster.ui.admin.ReportScreen;
import com.minecraftcitiesnetwork.pollster.ui.player.PlayerFlow;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.exception.NoPermissionException;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.internal.CommandRegistrationHandler;
import org.incendo.cloud.paper.util.sender.PlayerSource;
import org.incendo.cloud.paper.util.sender.Source;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Runs the real command trees through Cloud without a server. The test manager answers permission
 * checks the way Paper's does, by asking the sender, so each command's declared node and sender type
 * are what is under test. Brigadier registration itself is only exercised on a live server.
 */
class CommandPermissionTest {

    private static final String SURVEY_ID = "poll-one";

    /** A Cloud manager with no platform: permissions are asked of the Bukkit sender. */
    private static final class TestManager extends CommandManager<Source> {
        TestManager() {
            super(ExecutionCoordinator.simpleCoordinator(), CommandRegistrationHandler.nullCommandRegistrationHandler());
        }

        @Override
        public boolean hasPermission(@NotNull Source sender, @NotNull String permission) {
            return permission.isEmpty() || sender.source().hasPermission(permission);
        }
    }

    /** A sender of any kind, as Paper's mapper would wrap the console or a command block. */
    private record GenericTestSource(CommandSender source) implements Source {
        @Override
        public CommandSourceStack stack() {
            throw new UnsupportedOperationException();
        }
    }

    private final SurveyService service = mock(SurveyService.class);
    private final ReportPublisher publisher = mock(ReportPublisher.class);
    private final List<String> opened = new ArrayList<>();
    private final ReportScreen.Opener opener = (player, id) -> this.opened.add(id);
    private final PlayerFlow flow = mock(PlayerFlow.class);
    private final AdminUi adminUi = mock(AdminUi.class);
    private final DialogRenderer renderer = mock(DialogRenderer.class);
    private final AtomicInteger reloads = new AtomicInteger();
    private final Set<String> granted = new HashSet<>();
    private final List<Component> sent = new ArrayList<>();
    private Messages messages;
    private TestManager manager;

    @BeforeEach
    void setUp() throws IOException {
        this.messages = BundledMessages.load();
        SurveyDefinition survey = new SurveyDefinition(SURVEY_ID, "Name", "", SurveyStatus.OPEN, false, false,
                false, List.of(), List.of());
        when(this.service.survey(anyString())).thenReturn(Optional.empty());
        when(this.service.survey(SURVEY_ID)).thenReturn(Optional.of(survey));
        when(this.service.surveys()).thenReturn(List.of(survey));
        when(this.service.responseCounts()).thenReturn(new CompletableFuture<>());
        when(this.adminUi.service()).thenReturn(this.service);
        when(this.publisher.publish(any(), anyString())).thenReturn(CompletableFuture.completedFuture(null));
        when(this.publisher.export(any(), anyString())).thenReturn(CompletableFuture.completedFuture(null));

        this.manager = new TestManager();
        new PollsterCommand(this.adminUi, this.renderer, () -> {
            this.reloads.incrementAndGet();
            return CompletableFuture.completedFuture(new LoadReport(1, Map.of()));
        }, () -> this.messages).register(this.manager);
        new ReportCommands(this.service, this.publisher, this.opener, () -> this.messages).register(this.manager);
        new SurveysCommand(this.flow, () -> this.messages).register(this.manager);
    }

    private <T extends CommandSender> T withPermissions(T sender) {
        when(sender.hasPermission(anyString()))
                .thenAnswer(call -> this.granted.contains(call.<String>getArgument(0)));
        doAnswer(call -> this.sent.add(call.getArgument(0)))
                .when(sender).sendMessage(any(Component.class));
        return sender;
    }

    private Source player(String... permissions) {
        this.granted.addAll(List.of(permissions));
        Player player = withPermissions(mock(Player.class));
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        PlayerSource source = mock(PlayerSource.class);
        when(source.source()).thenReturn(player);
        return source;
    }

    private Source console(String... permissions) {
        this.granted.addAll(List.of(permissions));
        return new GenericTestSource(withPermissions(mock(ConsoleCommandSender.class)));
    }

    private void run(Source sender, String input) {
        this.manager.commandExecutor().executeCommand(sender, input).join();
    }

    private Throwable refused(Source sender, String input) {
        CompletionException thrown = assertThrows(CompletionException.class, () -> run(sender, input));
        return thrown.getCause();
    }

    private void assertNothingHappened() {
        assertEquals(0, this.reloads.get());
        assertTrue(this.opened.isEmpty());
        verify(this.service, never()).survey(anyString());
        verify(this.service, never()).responseCounts();
        verifyNoInteractions(this.publisher, this.flow, this.renderer);
    }

    // ---- refused without the node --------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"pollster", "pollster reload", "pollster report " + SURVEY_ID,
            "pollster publish " + SURVEY_ID, "pollster export " + SURVEY_ID,
            "surveys", "survey", "surveys resume", "survey resume"})
    void everyCommand_refusesAPlayerWithNoPermissions(String input) {
        assertInstanceOf(NoPermissionException.class, refused(player(), input));
        assertNothingHappened();
    }

    @ParameterizedTest
    @ValueSource(strings = {"pollster reload", "pollster report " + SURVEY_ID,
            "pollster publish " + SURVEY_ID, "pollster export " + SURVEY_ID, "surveys", "surveys resume"})
    void everyCommand_refusesAConsoleWithNoPermissions(String input) {
        assertInstanceOf(NoPermissionException.class, refused(console(), input));
        assertNothingHappened();
    }

    @ParameterizedTest
    @ValueSource(strings = {"pollster report nope", "pollster publish nope", "pollster export nope"})
    void reportCommands_refuseBeforeLookingUpTheSurvey_soUnknownIdsRevealNothing(String input) {
        assertInstanceOf(NoPermissionException.class, refused(player(Permissions.ADMIN), input));
        assertNothingHappened();
        assertTrue(this.sent.isEmpty());
    }

    @Test
    void editor_isRefusedWithOnlyTheReloadOrReportNode() {
        Source sender = player("pollster.admin.reload", Permissions.ADMIN_REPORT, "pollster.use");
        assertInstanceOf(NoPermissionException.class, refused(sender, "pollster"));
        assertNothingHappened();
    }

    @Test
    void reload_isRefusedWithOnlyTheEditorNode() {
        Source sender = player(Permissions.ADMIN, Permissions.ADMIN_REPORT, "pollster.use");
        assertInstanceOf(NoPermissionException.class, refused(sender, "pollster reload"));
        assertNothingHappened();
    }

    @ParameterizedTest
    @ValueSource(strings = {"pollster report " + SURVEY_ID, "pollster publish " + SURVEY_ID,
            "pollster export " + SURVEY_ID})
    void reportCommands_areRefusedWithOnlyTheEditorAndReloadNodes(String input) {
        Source sender = player(Permissions.ADMIN, "pollster.admin.reload", "pollster.use");
        assertInstanceOf(NoPermissionException.class, refused(sender, input));
        assertNothingHappened();
    }

    @ParameterizedTest
    @ValueSource(strings = {"surveys", "surveys resume"})
    void playerCommands_areRefusedToAnAdminWithoutPollsterUse(String input) {
        Source sender = player(Permissions.ADMIN, "pollster.admin.reload", Permissions.ADMIN_REPORT);
        assertInstanceOf(NoPermissionException.class, refused(sender, input));
        assertNothingHappened();
    }

    // ---- allowed with the node -----------------------------------------------------------------

    @Test
    void editor_opensForAPlayerWithPollsterAdmin() {
        run(player(Permissions.ADMIN), "pollster");
        verify(this.service).responseCounts();
    }

    @Test
    void editor_whoseCountsFailWithNoMessage_namesTheFailureInsteadOfNull() {
        when(this.service.responseCounts()).thenReturn(CompletableFuture.failedFuture(
                new CompletionException(new IllegalStateException())));
        run(player(Permissions.ADMIN), "pollster");
        assertEquals(List.of(this.messages.messageFor(MessageKeys.EDITOR_SAVE_FAILED,
                MessageContainer.value("reason", "IllegalStateException"))), this.sent);
    }

    @Test
    void reload_runsForAPlayerWithTheReloadNode() {
        run(player("pollster.admin.reload"), "pollster reload");
        assertEquals(1, this.reloads.get());
    }

    @Test
    void report_opensForAPlayerWithTheReportNode() {
        run(player(Permissions.ADMIN_REPORT), "pollster report " + SURVEY_ID);
        assertEquals(List.of(SURVEY_ID), this.opened);
    }

    @Test
    void reportCommands_unknownSurveyIsReportedWithoutRunningTheAction() {
        Source sender = player(Permissions.ADMIN_REPORT);
        run(sender, "pollster report nope");
        run(sender, "pollster publish nope");
        run(sender, "pollster export nope");
        assertTrue(this.opened.isEmpty());
        verifyNoInteractions(this.publisher);
        Component unknown = this.messages.messageFor(MessageKeys.REPORT_UNKNOWN_SURVEY,
                MessageContainer.value("id", "nope"));
        assertEquals(List.of(unknown, unknown, unknown), this.sent);
    }

    @Test
    void surveys_opensTheListForAPlayerWithPollsterUse() {
        run(player("pollster.use"), "surveys");
        verify(this.flow).openList(any());
    }

    @Test
    void surveysResume_resumesForAPlayerWithPollsterUse() {
        run(player("pollster.use"), "survey resume");
        verify(this.flow).resume(any());
    }

    // ---- console -------------------------------------------------------------------------------

    @Test
    void editor_fromTheConsoleSaysItIsForPlayers_withEveryNode() {
        Source console = console(Permissions.ADMIN, "pollster.admin.reload", Permissions.ADMIN_REPORT,
                "pollster.use");
        run(console, "pollster");
        assertTrue(this.opened.isEmpty());
        assertEquals(List.of(this.messages.messageFor(MessageKeys.EDITOR_PLAYER_ONLY)), this.sent);
    }

    @Test
    void editor_fromTheConsoleSaysItIsForPlayers_withOnlyPollsterAdmin() {
        run(console(Permissions.ADMIN), "pollster");
        assertTrue(this.opened.isEmpty());
        assertEquals(List.of(this.messages.messageFor(MessageKeys.EDITOR_PLAYER_ONLY)), this.sent);
    }

    @Test
    void reload_runsFromTheConsole() {
        run(console("pollster.admin.reload"), "pollster reload");
        assertEquals(1, this.reloads.get());
    }

    @Test
    void publishAndExport_runFromTheConsole() {
        Source console = console(Permissions.ADMIN_REPORT);
        run(console, "pollster publish " + SURVEY_ID);
        run(console, "pollster export " + SURVEY_ID);
        verify(this.publisher).publish(console.source(), SURVEY_ID);
        verify(this.publisher).export(console.source(), SURVEY_ID);
    }

    @Test
    void report_fromTheConsoleSendsThePlayerOnlyMessage() {
        run(console(Permissions.ADMIN_REPORT), "pollster report " + SURVEY_ID);
        assertTrue(this.opened.isEmpty());
        assertEquals(List.of(this.messages.messageFor(MessageKeys.REPORT_PLAYER_ONLY)), this.sent);
    }

    @ParameterizedTest
    @ValueSource(strings = {"surveys", "survey resume"})
    void playerCommands_fromTheConsoleSendThePlayerOnlyMessage(String input) {
        run(console("pollster.use"), input);
        verifyNoInteractions(this.flow);
        assertEquals(List.of(this.messages.messageFor(MessageKeys.SURVEY_PLAYER_ONLY)), this.sent);
    }
}
