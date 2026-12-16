package com.minecraftcitiesnetwork.pollster.ui.admin;

import com.minecraftcitiesnetwork.pollster.Failures;
import com.minecraftcitiesnetwork.pollster.Permissions;
import com.minecraftcitiesnetwork.pollster.SurveyService;
import com.minecraftcitiesnetwork.pollster.api.model.Question;
import com.minecraftcitiesnetwork.pollster.api.model.QuestionType;
import com.minecraftcitiesnetwork.pollster.api.report.OptionResult;
import com.minecraftcitiesnetwork.pollster.api.report.QuestionReport;
import com.minecraftcitiesnetwork.pollster.api.report.SurveyReport;
import com.minecraftcitiesnetwork.pollster.publish.ReportPublisher;
import com.minecraftcitiesnetwork.pollster.ui.Button;
import com.minecraftcitiesnetwork.pollster.ui.DialogRenderer;
import com.minecraftcitiesnetwork.pollster.ui.Screen;
import com.minecraftcitiesnetwork.pollster.ui.ScreenContext;
import com.minecraftcitiesnetwork.pollster.ui.Screens;
import com.minecraftcitiesnetwork.pollster.ui.StaffText;
import com.minecraftcitiesnetwork.pollster.ui.Style;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;

import static com.minecraftcitiesnetwork.pollster.config.MessageKeys.*;
import static com.minecraftcitiesnetwork.pollster.ui.admin.AdminSupport.v;

/**
 * The in-game report for one survey: totals, a bar per option, and buttons to view text answers,
 * publish and export. Built fresh from a {@link SurveyReport} each time it is opened.
 */
public final class ReportScreen {

    static final int BAR_BLOCKS = 10;
    static final String FILLED = "█";
    static final String EMPTY = "░";

    private ReportScreen() {
    }

    /**
     * What the report screens need from the rest of the plugin.
     *
     * @param back reopens the survey hub; given the clicking context and the survey id
     */
    public record Deps(@NotNull Style style, @Nullable DialogRenderer renderer, @Nullable SurveyService service,
                       @Nullable ReportPublisher publisher, @NotNull BiConsumer<ScreenContext, String> back) {
    }

    /** Why the report failed: the service's configured refusal (a gone survey), or the failure's own words. */
    private static Component why(Deps deps, Throwable error) {
        String refusal = Failures.refusalKey(error);
        return refusal != null ? deps.style().message(refusal) : Component.text(Failures.describe(error));
    }

    /** What the Publish and Export buttons call: the publisher, the player who clicked, the survey id. */
    @FunctionalInterface
    private interface PublisherAction {
        void run(ReportPublisher publisher, Player player, String surveyId);
    }

    /**
     * Starts the publisher's work, then rebuilds the screen so the dialog stays current; the result
     * (a link, or a file path) arrives in chat when the work ends.
     */
    private static Button publisherButton(Deps deps, SurveyReport report, String labelKey, PublisherAction action) {
        return Button.of(deps.style().primary(deps.style().text(labelKey)), ctx -> {
            if (deps.publisher() != null) {
                action.run(deps.publisher(), ctx.player(), report.survey().id());
            }
            ctx.open(create(deps, report));
        });
    }

    /** Opens the report for a survey id; the admin UI wires one into its hub as the Report button. */
    @FunctionalInterface
    public interface Opener {
        void open(@NotNull Player player, @NotNull String surveyId);
    }

    /**
     * Shows a loading notice, fetches the report, then shows it (or an error). A player without
     * {@code pollster.admin.report} is refused before anything is fetched.
     */
    public static @NotNull Opener opener(@NotNull Deps deps) {
        DialogRenderer renderer = Objects.requireNonNull(deps.renderer());
        SurveyService service = Objects.requireNonNull(deps.service());
        return (player, surveyId) -> {
            if (!requirement(deps.style()).admit(player)) {
                return;
            }
            renderer.show(player, Screens.loading(deps.style(), deps.style().text(REPORT_SCREEN_LOADING_TITLE)));
            service.report(surveyId).whenComplete((report, error) -> {
                // report() completes on the main thread, where dialogs may be shown.
                if (error != null) {
                    renderer.show(player, Screens.error(deps.style(), deps.style().text(REPORT_SCREEN_LOAD_FAILED),
                            List.of(why(deps, error)), ScreenContext::close));
                } else {
                    renderer.show(player, create(deps, report));
                }
            });
        };
    }

    /**
     * Starts a report screen, which needs {@code pollster.admin.report} to be seen or clicked: Paper
     * keeps a dialog's buttons for minutes after the player may have lost it.
     */
    static @NotNull Screen.Builder builder(@NotNull Style style, @NotNull String title) {
        return Screen.builder(style.title(title)).requiring(requirement(style));
    }

    private static Screen.Requirement requirement(Style style) {
        return new Screen.Requirement(Permissions.ADMIN_REPORT, style::noPermission);
    }

    public static @NotNull Screen create(@NotNull Deps deps, @NotNull SurveyReport report) {
        Style style = deps.style();
        String surveyId = report.survey().id();
        Screen.Builder screen = builder(style, style.text(REPORT_SCREEN_TITLE, v("name", StaffText.plain(report.survey().name()))));

        String average = report.averageSeconds().isPresent()
                ? formatSeconds(style, Math.round(report.averageSeconds().getAsDouble()))
                : style.text(REPORT_SCREEN_NOT_AVAILABLE);
        screen.body(style.label(style.text(REPORT_SCREEN_PARTICIPANTS), Component.text(report.participants())));
        screen.body(style.label(style.text(REPORT_SCREEN_AVERAGE_TIME), Component.text(average)));

        for (QuestionReport questionReport : report.questions()) {
            Question question = questionReport.question();
            screen.body(Component.empty());
            String text = StaffText.plain(question.text());
            screen.body(style.edit(text));
            if (questionReport.shownTo() < report.participants()) {
                screen.body(Component.text(style.text(REPORT_SCREEN_SHOWN_TO,
                        v("shown", questionReport.shownTo()),
                        v("total", report.participants())), NamedTextColor.GRAY));
            }
            if (question.type() == QuestionType.TEXT) {
                screen.body(Component.text(style.text(REPORT_SCREEN_ANSWERS_COUNT,
                        v("count", questionReport.texts().size())),
                        NamedTextColor.GRAY));
                screen.button(new Button(style.edit(style.text(REPORT_SCREEN_VIEW_ANSWERS)),
                        Component.text(text), Button.DEFAULT_WIDTH,
                        ctx -> ctx.open(TextAnswersScreen.create(deps, report, question.key(), 0))));
                continue;
            }
            for (OptionResult option : questionReport.options()) {
                // Option labels are staff text, shown as plain words like the rest of the report.
                screen.body(Component.text(bar(option.percent()) + " ", NamedTextColor.GREEN)
                        .append(Component.text(Math.round(option.percent()) + "% ", NamedTextColor.YELLOW))
                        .append(Component.text(StaffText.plain(option.label()), NamedTextColor.WHITE))
                        .append(Component.text(" (" + option.votes() + ")", NamedTextColor.GRAY)));
            }
        }

        screen.button(publisherButton(deps, report, REPORT_SCREEN_PUBLISH, ReportPublisher::publish));
        screen.button(publisherButton(deps, report, REPORT_SCREEN_EXPORT, ReportPublisher::export));
        // Back leads to the editor, whose screens need pollster.admin: a player with only the report
        // node is refused there by the renderer.
        screen.button(Button.of(style.back(), ctx -> deps.back().accept(ctx, surveyId)));
        return screen.columns(2).build();
    }

    /** A bar of {@value #BAR_BLOCKS} blocks, one filled block per 10 percent, rounded. */
    static @NotNull String bar(double percent) {
        int filled = (int) Math.max(0, Math.min(BAR_BLOCKS, Math.round(percent / 100.0 * BAR_BLOCKS)));
        return FILLED.repeat(filled) + EMPTY.repeat(BAR_BLOCKS - filled);
    }

    private static String formatSeconds(Style style, long seconds) {
        return seconds >= 60
                ? style.text(REPORT_SCREEN_DURATION_MINUTES, v("minutes", seconds / 60),
                        v("seconds", seconds % 60))
                : style.text(REPORT_SCREEN_DURATION_SECONDS, v("seconds", seconds));
    }
}
