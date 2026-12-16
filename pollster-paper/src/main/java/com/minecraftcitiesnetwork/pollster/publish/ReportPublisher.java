package com.minecraftcitiesnetwork.pollster.publish;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.pollster.Failures;
import com.minecraftcitiesnetwork.pollster.SurveyService;
import com.minecraftcitiesnetwork.pollster.backend.SurveyStateRecord;
import com.minecraftcitiesnetwork.pollster.config.MessageKeys;
import com.minecraftcitiesnetwork.pollster.config.Messages;
import com.minecraftcitiesnetwork.pollster.config.Settings;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/**
 * Publishes or exports a survey's report and tells the admin the outcome in chat. Network and
 * file work run off the main thread; every chat line is sent back on the main thread.
 */
public final class ReportPublisher {

    private final SurveyService service;
    private final SnapshotBuilder snapshots;
    private final PasteClient paste;
    private final ExportWriter exports;
    private final Supplier<Settings> settings;
    private final Supplier<Messages> messages;
    private final Path exportsDir;
    private final Clock clock;
    private final Executor io;
    private final Executor mainThread;

    public ReportPublisher(@NotNull SurveyService service, @NotNull SnapshotBuilder snapshots,
                           @NotNull PasteClient paste, @NotNull ExportWriter exports,
                           @NotNull Supplier<Settings> settings, @NotNull Supplier<Messages> messages,
                           @NotNull Path exportsDir, @NotNull Clock clock,
                           @NotNull Executor io, @NotNull Executor mainThread) {
        this.service = service;
        this.snapshots = snapshots;
        this.paste = paste;
        this.exports = exports;
        this.settings = settings;
        this.messages = messages;
        this.exportsDir = exportsDir;
        this.clock = clock;
        this.io = io;
        this.mainThread = mainThread;
    }

    /** Uploads the report and sends {@code publish.success} (clickable link) or {@code publish.failed}. */
    public @NotNull CompletableFuture<Void> publish(@NotNull Audience sender, @NotNull String surveyId) {
        Settings.Publishing publishing = this.settings.get().publishing();
        return snapshotBytes(surveyId)
                .thenCompose(json -> this.paste.upload(json, URI.create(publishing.pasteUrl()),
                        URI.create(publishing.viewerUrl()), publishing.timeout()))
                .handleAsync((result, error) -> error != null ? failed(MessageKeys.PUBLISH_FAILED, error)
                        : switch (result) {
                            case PublishResult.Published published -> this.messages.get().messageFor(
                                    MessageKeys.PUBLISH_SUCCESS, MessageContainer.markup("link", link(published.link())));
                            case PublishResult.Failed failed -> this.messages.get().messageFor(
                                    MessageKeys.PUBLISH_FAILED, MessageContainer.value("reason", failed.reason()));
                        }, this.mainThread)
                .thenAccept(sender::sendMessage);
    }

    /** Writes the report to the exports folder and sends {@code export.success} or {@code export.failed}. */
    public @NotNull CompletableFuture<Void> export(@NotNull Audience sender, @NotNull String surveyId) {
        return snapshotBytes(surveyId)
                .thenApplyAsync(json -> {
                    try {
                        return this.exports.write(this.exportsDir, surveyId, json, this.clock.instant());
                    } catch (IOException e) {
                        throw new CompletionException(e);
                    }
                }, this.io)
                .handleAsync((path, error) -> error == null
                        ? this.messages.get().messageFor(MessageKeys.EXPORT_SUCCESS,
                                MessageContainer.value("path", path.toString()))
                        : failed(MessageKeys.EXPORT_FAILED, error), this.mainThread)
                .thenAccept(sender::sendMessage);
    }

    private CompletableFuture<byte[]> snapshotBytes(String surveyId) {
        // report() completes on the main thread, so the cached state is read there. Building and
        // serialising grow with the answers, so they run on the IO executor, and so does the
        // upload that follows.
        return this.service.report(surveyId).thenCompose(report -> {
            Optional<SurveyStateRecord> state = this.service.cachedState(surveyId);
            Instant opened = state.map(SurveyStateRecord::openedAt).orElse(null);
            Instant closed = state.map(SurveyStateRecord::closedAt).orElse(null);
            return CompletableFuture.supplyAsync(
                    () -> this.snapshots.toBytes(this.snapshots.build(report, opened, closed)), this.io);
        });
    }

    /**
     * A failure as the sender sees it: a refusal the service words itself (such as a survey deleted
     * meanwhile) in its configured words, anything else as {@code failedKey} with the reason.
     */
    private Component failed(String failedKey, Throwable error) {
        String refusal = Failures.refusalKey(error);
        return refusal != null ? this.messages.get().messageFor(refusal)
                : this.messages.get().messageFor(failedKey, MessageContainer.value("reason", Failures.describe(error)));
    }

    private static Component link(URI uri) {
        String url = uri.toString();
        return Component.text(url, NamedTextColor.AQUA, TextDecoration.UNDERLINED)
                .clickEvent(ClickEvent.openUrl(url));
    }
}
