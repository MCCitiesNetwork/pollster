package com.minecraftcitiesnetwork.pollster.ui.admin;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.pollster.SurveyService.SurveyLock;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyIds;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyStatus;
import com.minecraftcitiesnetwork.pollster.ui.Button;
import com.minecraftcitiesnetwork.pollster.ui.Input;
import com.minecraftcitiesnetwork.pollster.ui.Screen;
import com.minecraftcitiesnetwork.pollster.ui.ScreenContext;
import com.minecraftcitiesnetwork.pollster.ui.Screens;
import com.minecraftcitiesnetwork.pollster.ui.StaffText;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

import static com.minecraftcitiesnetwork.pollster.config.MessageKeys.*;
import static com.minecraftcitiesnetwork.pollster.ui.admin.AdminSupport.t;
import static com.minecraftcitiesnetwork.pollster.ui.admin.AdminSupport.v;

/** One survey's settings and actions, each button showing its current value. */
public final class HubScreen {

    private HubScreen() {
    }

    /** Shows the loading notice, then a fresh hub built from the survey's current file and response count. */
    public static void open(@NotNull AdminUi ui, @NotNull ScreenContext ctx, @NotNull String surveyId) {
        ctx.open(AdminSupport.loading(ui));
        show(ui, ctx, surveyId);
    }

    private static void show(AdminUi ui, ScreenContext ctx, String id) {
        AdminSupport.withSurvey(ui, ctx, id, survey -> ui.service().responseCount(id).whenComplete((count, error) -> {
            if (error != null) {
                ctx.open(AdminSupport.failure(ui, error, c -> AdminListScreen.open(ui, c)));
                return;
            }
            ctx.open(create(ui, survey, ui.service().lock(id), count));
        }));
    }

    public static @NotNull Screen create(@NotNull AdminUi ui, @NotNull SurveyDefinition s, @NotNull SurveyLock lock,
                                         int responses) {
        String id = s.id();
        boolean draft = s.status().contentEditable();
        // The survey name is staff-authored MiniMessage, rendered with the restricted renderer and
        // inserted as markup. Its formatting is kept only when it fits: cutting raw text could split a tag.
        String plainName = StaffText.plain(s.name());
        String words = AdminSupport.oneLine(plainName);
        Component name = words.length() <= 40 ? StaffText.render(AdminSupport.oneLine(s.name()))
                : Component.text(AdminSupport.truncate(words, 40));
        Screen.Builder b = AdminSupport.screen(ui, ui.messages().messageFor(EDITOR_HUB_TITLE, MessageContainer.markup("name", name)));
        field(ui, b, EDITOR_LABEL_ID, id);
        field(ui, b, EDITOR_LABEL_STATUS, s.status().name());
        field(ui, b, EDITOR_LABEL_RESPONSES, String.valueOf(responses));
        field(ui, b, EDITOR_LABEL_QUESTIONS, String.valueOf(s.questions().size()));
        field(ui, b, EDITOR_LABEL_ANONYMOUS, AdminSupport.yesNo(ui, s.anonymous()));
        field(ui, b, EDITOR_LABEL_FEATURED, AdminSupport.yesNo(ui, s.featured()));
        field(ui, b, EDITOR_LABEL_REQUIRES_PERMISSION, AdminSupport.yesNo(ui, s.requiresPermission()));
        field(ui, b, EDITOR_LABEL_REWARDS, String.valueOf(s.rewards().size()));
        if (AdminSupport.showsLockWarning(s.status(), lock)) {
            b.body(Component.text(t(ui, EDITOR_HUB_LOCKED_WARNING), NamedTextColor.RED));
        }

        // A closed survey cannot change at all, and anonymity only changes in a draft. Those fields
        // stay clickable (they explain why, or open read-only) but are drawn gray so they do not look active.
        boolean editable = s.status().settingsEditable();
        b.button(Button.of(AdminSupport.valued(ui, t(ui, EDITOR_LABEL_NAME), plainName, editable), ctx -> editName(ui, ctx, id)));
        b.button(Button.of(AdminSupport.valued(ui, t(ui, EDITOR_LABEL_DESCRIPTION), StaffText.plain(s.description()), editable),
                ctx -> editDescription(ui, ctx, id)));
        b.button(Button.of(AdminSupport.valued(ui, t(ui, EDITOR_LABEL_QUESTIONS), "(" + s.questions().size() + ")", editable),
                ctx -> AdminSupport.withSurvey(ui, ctx, id, fresh -> ctx.open(QuestionListScreen.create(ui, fresh)))));
        b.button(Button.of(AdminSupport.valued(ui, t(ui, EDITOR_LABEL_REWARDS), "(" + s.rewards().size() + ")", editable),
                ctx -> AdminSupport.withSurvey(ui, ctx, id, fresh -> ctx.open(RewardsScreen.create(ui, fresh)))));
        b.button(Button.of(AdminSupport.valued(ui, t(ui, EDITOR_LABEL_ANONYMOUS), AdminSupport.yesNo(ui, s.anonymous()), draft), ctx -> toggleAnonymous(ui, ctx, id)));
        b.button(Button.of(AdminSupport.valued(ui, t(ui, EDITOR_LABEL_FEATURED), AdminSupport.yesNo(ui, s.featured()), editable), ctx -> toggle(ui, ctx, id,
                fresh -> fresh.withFeatured(!fresh.featured()))));
        b.button(Button.of(AdminSupport.valued(ui, t(ui, EDITOR_LABEL_REQUIRES_PERMISSION), AdminSupport.yesNo(ui, s.requiresPermission()), editable),
                ctx -> toggle(ui, ctx, id, fresh -> fresh.withRequiresPermission(!fresh.requiresPermission()))));
        b.button(Button.of(ui.style().edit(t(ui, EDITOR_HUB_PREVIEW)), ctx -> preview(ui, ctx, id)));
        // Reports have their own node, pollster.admin.report, which the report opener checks.
        b.button(Button.of(ui.style().edit(t(ui, EDITOR_HUB_REPORT)), ctx -> ui.report().open(ctx.player(), id)));
        b.button(switch (s.status()) {
            case DRAFT -> Button.of(ui.style().primary(t(ui, EDITOR_HUB_OPEN)), ctx -> openSurvey(ui, ctx, id));
            case OPEN -> Button.of(ui.style().danger(t(ui, EDITOR_HUB_CLOSE)), ctx -> closeSurvey(ui, ctx, id));
            case CLOSED -> Button.of(ui.style().primary(t(ui, EDITOR_HUB_REOPEN)), ctx -> reopenSurvey(ui, ctx, id));
        });
        b.button(Button.of(ui.style().edit(t(ui, EDITOR_HUB_DUPLICATE)), ctx -> ctx.open(duplicate(ui, id, null))));
        b.button(Button.of(ui.style().danger(t(ui, EDITOR_HUB_DELETE)), ctx -> deleteFlow(ui, ctx, id)));
        b.button(AdminListScreen.back(ui));
        return b.columns(2).build();
    }

    // --- actions ---------------------------------------------------------------------------

    /**
     * Runs {@code action} with the current survey if its status is {@code allowed}; otherwise explains
     * why with the message under {@code refusalKey}. Saves check the same rules again in the service.
     */
    private static void whenStatus(AdminUi ui, ScreenContext ctx, String id, Predicate<SurveyStatus> allowed,
                                   String refusalKey, Consumer<SurveyDefinition> action) {
        AdminSupport.withSurvey(ui, ctx, id, fresh -> {
            if (!allowed.test(fresh.status())) {
                ctx.open(AdminSupport.surveyNotice(ui, refusalKey, c -> open(ui, c, id)));
                return;
            }
            action.accept(fresh);
        });
    }

    /** Runs {@code action} with the current survey once it passes validation; otherwise lists the problems. */
    private static void whenValid(AdminUi ui, ScreenContext ctx, String id, Consumer<SurveyDefinition> action) {
        AdminSupport.withSurvey(ui, ctx, id, fresh -> {
            var problems = AdminSupport.problems(ui, fresh);
            if (!problems.isEmpty()) {
                ctx.open(AdminSupport.problemsScreen(ui, problems, c -> open(ui, c, id)));
                return;
            }
            action.accept(fresh);
        });
    }

    /** {@link AdminSupport#act}, with a failure shown over OK back to the hub of {@code backId}. */
    /** One "Label: value" row of the hub's summary. */
    private static void field(AdminUi ui, Screen.Builder b, String labelKey, String value) {
        b.body(ui.style().label(t(ui, labelKey), Component.text(value)));
    }

    private static <T> void act(AdminUi ui, ScreenContext ctx, String backId, Supplier<CompletableFuture<T>> call,
                                Consumer<T> done) {
        AdminSupport.act(ui, ctx, call, error -> ctx.open(AdminSupport.failure(ui, error, c -> open(ui, c, backId))), done);
    }

    /** Saves the change to the survey as it is now and shows the fresh hub; the service refuses a closed survey. */
    private static void toggle(AdminUi ui, ScreenContext ctx, String id, UnaryOperator<SurveyDefinition> change) {
        AdminSupport.withSurvey(ui, ctx, id, fresh -> saveAndShow(ui, ctx, id, change.apply(fresh)));
    }

    /** Anonymity has its own reason: it only ever changes in a draft. */
    private static void toggleAnonymous(AdminUi ui, ScreenContext ctx, String id) {
        whenStatus(ui, ctx, id, SurveyStatus::contentEditable, EDITOR_ANONYMOUS_LOCKED,
                fresh -> saveAndShow(ui, ctx, id, fresh.withAnonymous(!fresh.anonymous())));
    }

    private static void saveAndShow(AdminUi ui, ScreenContext ctx, String id, SurveyDefinition updated) {
        act(ui, ctx, id, () -> ui.service().save(updated), ignored -> show(ui, ctx, id));
    }

    /** A closed survey cannot change at all, so its text fields say so before an editor opens. */
    private static void editName(AdminUi ui, ScreenContext ctx, String id) {
        whenStatus(ui, ctx, id, SurveyStatus::settingsEditable, EDITOR_READ_ONLY,
                fresh -> ctx.open(textEdit(ui, id, t(ui, EDITOR_LABEL_NAME), fresh.name(), false, AdminSupport.NAME_MAX, null,
                        fresh::withName)));
    }

    private static void editDescription(AdminUi ui, ScreenContext ctx, String id) {
        whenStatus(ui, ctx, id, SurveyStatus::settingsEditable, EDITOR_READ_ONLY,
                fresh -> ctx.open(textEdit(ui, id, t(ui, EDITOR_LABEL_DESCRIPTION), fresh.description(), true,
                        AdminSupport.DESCRIPTION_MAX, null, fresh::withDescription)));
    }

    /**
     * A one-input screen. A refused save (a blank name, say) reopens it with the service's reason
     * shown above the input.
     */
    private static Screen textEdit(AdminUi ui, String id, String field, String initial, boolean multiline, int max,
                                   @Nullable Component error, Function<String, SurveyDefinition> apply) {
        return AdminSupport.screen(ui, t(ui, EDITOR_HUB_EDIT_TITLE, v("field", field.toLowerCase(Locale.ROOT))))
                .bodyIfPresent(error)
                .input(new Input.TextInput("value", Component.text(field), initial, max, multiline))
                .button(Button.of(ui.style().primary(t(ui, EDITOR_COMMON_SAVE)), ctx -> {
                    String value = ctx.strippedText("value");
                    AdminSupport.act(ui, ctx, () -> ui.service().save(apply.apply(value)),
                            problem -> ctx.open(textEdit(ui, id, field, value, multiline, max,
                                    AdminSupport.reason(ui, problem), apply)),
                            ignored -> show(ui, ctx, id));
                }))
                .button(Button.of(ui.style().cancel(), ctx -> open(ui, ctx, id)))
                .columns(2)
                .build();
    }

    private static void preview(AdminUi ui, ScreenContext ctx, String id) {
        whenValid(ui, ctx, id, fresh -> ui.preview().preview(ctx.player(), fresh));
    }

    private static void openSurvey(AdminUi ui, ScreenContext ctx, String id) {
        whenValid(ui, ctx, id, fresh -> ctx.open(Screens.confirm(ui.style(), t(ui, EDITOR_HUB_OPEN_TITLE),
                ui.messages().messageFor(EDITOR_OPEN_WARNING),
                c -> act(ui, c, id, () -> ui.service().open(id), result -> show(ui, c, id)),
                c -> open(ui, c, id))));
    }

    private static void closeSurvey(AdminUi ui, ScreenContext ctx, String id) {
        // The service ends the players' sessions, so nobody submits into a closed survey.
        act(ui, ctx, id, () -> ui.service().close(id), ignored -> show(ui, ctx, id));
    }

    private static void reopenSurvey(AdminUi ui, ScreenContext ctx, String id) {
        act(ui, ctx, id, () -> ui.service().reopen(id), ignored -> show(ui, ctx, id));
    }

    private static Screen duplicate(AdminUi ui, String sourceId, @Nullable Component error) {
        return AdminSupport.screen(ui, t(ui, EDITOR_HUB_DUPLICATE_TITLE))
                .body(Component.text(t(ui, EDITOR_HUB_DUPLICATE_HINT), NamedTextColor.GRAY))
                .bodyIfPresent(error)
                .input(new Input.TextInput("survey_id", Component.text(t(ui, EDITOR_COMMON_NEW_ID)), "",
                        SurveyIds.MAX_LENGTH, false))
                .button(Button.of(ui.style().primary(t(ui, EDITOR_COMMON_CREATE)), ctx -> {
                    // The service decides whether the id is valid and free, and words its refusal.
                    String newId = ctx.strippedText("survey_id");
                    AdminSupport.act(ui, ctx, () -> ui.service().duplicate(sourceId, newId),
                            failure -> ctx.open(duplicate(ui, sourceId, AdminSupport.reason(ui, failure))),
                            copy -> show(ui, ctx, newId));
                }))
                .button(Button.of(ui.style().cancel(), ctx -> open(ui, ctx, sourceId)))
                .columns(2)
                .build();
    }

    /** Counts again on click: responses that arrived since the hub opened still earn the second confirm. */
    private static void deleteFlow(AdminUi ui, ScreenContext ctx, String id) {
        act(ui, ctx, id, () -> ui.service().responseCount(id), count -> confirmDelete(ui, ctx, id, count));
    }

    private static void confirmDelete(AdminUi ui, ScreenContext ctx, String id, int responses) {
        Consumer<ScreenContext> cancel = c -> open(ui, c, id);
        Consumer<ScreenContext> delete = c -> act(ui, c, id, () -> ui.service().delete(id),
                ignored -> AdminListScreen.open(ui, c));
        Component first = Component.text(responses > 0
                ? t(ui, EDITOR_HUB_DELETE_BODY_RESPONSES, v("id", id), v("count", responses))
                : t(ui, EDITOR_HUB_DELETE_BODY, v("id", id)), NamedTextColor.GRAY);
        if (responses == 0) {
            ctx.open(Screens.confirm(ui.style(), t(ui, EDITOR_HUB_DELETE_TITLE), first, delete, cancel));
            return;
        }
        Component second = Component.text(t(ui, EDITOR_HUB_REALLY_BODY, v("id", id), v("count", responses)),
                NamedTextColor.RED);
        ctx.open(Screens.confirm(ui.style(), t(ui, EDITOR_HUB_DELETE_TITLE), first,
                c -> c.open(Screens.confirm(ui.style(), t(ui, EDITOR_HUB_REALLY_TITLE), second, delete, cancel)),
                cancel));
    }
}
