package com.minecraftcitiesnetwork.pollster.ui.admin;

import com.minecraftcitiesnetwork.pollster.SurveyService;
import com.minecraftcitiesnetwork.pollster.config.Messages;
import com.minecraftcitiesnetwork.pollster.store.SurveyStore;
import com.minecraftcitiesnetwork.pollster.ui.Style;
import org.jetbrains.annotations.NotNull;

import java.util.function.Supplier;

/**
 * Everything the admin screens need, passed explicitly so screens stay static factories.
 * Messages are read through a supplier so {@code /pollster reload} takes effect immediately.
 *
 * @param preview starts a preview session of a survey for an admin
 * @param report  opens the report screen for a survey id
 */
public record AdminUi(@NotNull SurveyService service, @NotNull SurveyStore store,
                      @NotNull Supplier<Messages> messagesSource, @NotNull Style style,
                      @NotNull PreviewLauncher preview,
                      @NotNull ReportScreen.Opener report) {

    /** Fixed messages, for tests. */
    public AdminUi(@NotNull SurveyService service, @NotNull SurveyStore store, @NotNull Messages messages,
                   @NotNull Style style, @NotNull PreviewLauncher preview, @NotNull ReportScreen.Opener report) {
        this(service, store, () -> messages, style, preview, report);
    }

    public @NotNull Messages messages() {
        return this.messagesSource.get();
    }
}
