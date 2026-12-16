package com.minecraftcitiesnetwork.pollster.publish;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.pollster.SurveyLifecycleException;
import com.minecraftcitiesnetwork.pollster.SurveyService;
import com.minecraftcitiesnetwork.pollster.api.model.Option;
import com.minecraftcitiesnetwork.pollster.api.model.Question;
import com.minecraftcitiesnetwork.pollster.api.model.QuestionType;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyStatus;
import com.minecraftcitiesnetwork.pollster.api.report.SurveyReport;
import com.minecraftcitiesnetwork.pollster.config.BundledMessages;
import com.minecraftcitiesnetwork.pollster.config.MessageKeys;
import com.minecraftcitiesnetwork.pollster.config.Messages;
import com.minecraftcitiesnetwork.pollster.config.Settings;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

class ReportPublisherTest {

    @TempDir
    Path dir;

    private final SurveyService service = mock(SurveyService.class);
    private final PasteClient paste = mock(PasteClient.class);
    private final Audience sender = mock(Audience.class);
    /** Stands in for the server's main thread: work queued here runs only when the test says so. */
    private final ArrayDeque<Runnable> mainThread = new ArrayDeque<>();

    /** Stands in for the IO executor, the same way. */
    private final ArrayDeque<Runnable> io = new ArrayDeque<>();

    private final Messages messages = BundledMessages.load();

    private ReportPublisher publisher() {
        return publisher(new Settings(null, null, 0, null, null));
    }

    private ReportPublisher publisher(Settings settings) {
        return publisher(settings, Runnable::run);
    }

    private ReportPublisher publisher(Settings settings, Executor io) {
        Clock clock = Clock.fixed(Instant.parse("2026-10-22T12:00:00Z"), ZoneOffset.UTC);
        return new ReportPublisher(this.service, new SnapshotBuilder(clock), this.paste,
                new ExportWriter(), () -> settings, () -> this.messages, this.dir.resolve("exports"), clock,
                io, this.mainThread::add);
    }

    private void surveyWithReport() {
        SurveyDefinition survey = new SurveyDefinition("poll-one", "Poll", "", SurveyStatus.OPEN, true, false,
                false, List.of(), List.of(new Question("q", QuestionType.SINGLE, "Pick",
                List.of(new Option("a", "A"), new Option("b", "B")), true, 0, 0, null)));
        when(this.service.survey("poll-one")).thenReturn(Optional.of(survey));
        when(this.service.cachedState("poll-one")).thenReturn(Optional.empty());
        when(this.service.report("poll-one")).thenReturn(CompletableFuture.completedFuture(
                new SurveyReport(survey, 0, OptionalDouble.empty(), List.of())));
    }

    @Test
    void publish_buildsAndUploadsTheSnapshotOffTheMainThread() {
        // The snapshot grows with the answers; building, serialising and gzipping it must not
        // cost the server a tick.
        surveyWithReport();
        when(this.paste.upload(any(), any(), any(), any())).thenReturn(new CompletableFuture<>());
        publisher(new Settings(null, null, 0, null, null), this.io::add).publish(this.sender, "poll-one");

        verify(this.service).cachedState("poll-one");
        verify(this.paste, never()).upload(any(), any(), any(), any());
        assertEquals(1, this.io.size());
        this.io.poll().run();
        verify(this.paste).upload(any(), any(), any(), any());
    }

    @Test
    void publish_failureSendsReasonOnMainThread() throws Exception {
        surveyWithReport();
        when(this.paste.upload(any(), any(), any(), any())).thenReturn(
                CompletableFuture.completedFuture(new PublishResult.Failed("paste service timed out")));
        CompletableFuture<Void> done = publisher().publish(this.sender, "poll-one");

        // Nothing is sent until the main thread runs the hand-back.
        verify(this.sender, never()).sendMessage(any(Component.class));
        assertEquals(1, this.mainThread.size());
        this.mainThread.poll().run();
        done.join();

        ArgumentCaptor<Component> sent = ArgumentCaptor.forClass(Component.class);
        verify(this.sender).sendMessage(sent.capture());
        String text = PlainTextComponentSerializer.plainText().serialize(sent.getValue());
        assertTrue(text.contains("Could not publish the report: paste service timed out"), text);
    }

    @Test
    void publish_exceptionalUploadStillReportsReason() throws Exception {
        surveyWithReport();
        when(this.paste.upload(any(), any(), any(), any())).thenReturn(
                CompletableFuture.failedFuture(new IOException("connection refused")));
        CompletableFuture<Void> done = publisher().publish(this.sender, "poll-one");
        this.mainThread.poll().run();
        done.join();

        ArgumentCaptor<Component> sent = ArgumentCaptor.forClass(Component.class);
        verify(this.sender).sendMessage(sent.capture());
        String text = PlainTextComponentSerializer.plainText().serialize(sent.getValue());
        assertTrue(text.contains("Could not publish the report: connection refused"), text);
    }

    @Test
    void publishAndExport_ofASurveyThatIsGone_sayItIsUnavailable_inTheServicesOwnWords() {
        // The service decides a survey is gone; the publisher only words its refusal.
        when(this.service.report("gone")).thenReturn(CompletableFuture.failedFuture(
                new SurveyLifecycleException(SurveyLifecycleException.Reason.MISSING, "No survey 'gone'.")));
        ReportPublisher publisher = publisher();

        CompletableFuture<Void> published = publisher.publish(this.sender, "gone");
        CompletableFuture<Void> exported = publisher.export(this.sender, "gone");
        while (!this.mainThread.isEmpty()) {
            this.mainThread.poll().run();
        }
        published.join();
        exported.join();

        verify(this.service, Mockito.times(2)).report("gone");
        verify(this.sender, Mockito.times(2)).sendMessage(this.messages.messageFor(MessageKeys.SURVEY_UNAVAILABLE));
    }

    // A hand-edited publishing URL that is not a URI must give the sender a failure, not a silent error.

    private Component publish(String pasteUrl, String viewerUrl) {
        surveyWithReport();
        CompletableFuture<Void> done = publisher(new Settings(null, null, 0, null,
                new Settings.Publishing(pasteUrl, viewerUrl, Duration.ofSeconds(1)))).publish(this.sender, "poll-one");
        while (!this.mainThread.isEmpty()) {
            this.mainThread.poll().run();
        }
        done.join();
        ArgumentCaptor<Component> sent = ArgumentCaptor.forClass(Component.class);
        verify(this.sender).sendMessage(sent.capture());
        return sent.getValue();
    }

    private Component failedBecause(String reason) {
        return this.messages.messageFor(MessageKeys.PUBLISH_FAILED, MessageContainer.value("reason", reason));
    }

    /** What URI says about a bad URL, which is the reason the sender is given. */
    private static String uriError(String url) {
        try {
            URI.create(url);
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
        throw new AssertionError("expected " + url + " to be rejected");
    }

    @Test
    void pasteUrlThatIsNotAUri_failsWithoutUploading() {
        String bad = "https://paste example.org";
        Component sent = publish(bad, "https://viewer.example.org");
        verify(this.paste, never()).upload(any(), any(), any(), any());
        assertEquals(failedBecause(uriError(bad)), sent);
    }

    @Test
    void viewerUrlThatIsNotAUri_failsWithoutUploading() {
        String bad = "https://viewer example.org";
        Component sent = publish("https://paste.example.org", bad);
        verify(this.paste, never()).upload(any(), any(), any(), any());
        assertEquals(failedBecause(uriError(bad)), sent);
    }

    @Test
    void validUrlsArePassedToThePasteClientAsWritten() {
        when(this.paste.upload(any(), any(), any(), any())).thenReturn(
                CompletableFuture.completedFuture(new PublishResult.Failed("down")));
        publish("https://paste.example.org/", "http://localhost:8080/viewer");
        verify(this.paste).upload(any(), eq(URI.create("https://paste.example.org/")),
                eq(URI.create("http://localhost:8080/viewer")), eq(Duration.ofSeconds(1)));
    }
}
