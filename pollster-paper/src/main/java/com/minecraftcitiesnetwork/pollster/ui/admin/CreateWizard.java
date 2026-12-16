package com.minecraftcitiesnetwork.pollster.ui.admin;

import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyIds;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyStatus;
import com.minecraftcitiesnetwork.pollster.api.validation.ValidationProblem.Code;
import com.minecraftcitiesnetwork.pollster.ui.Button;
import com.minecraftcitiesnetwork.pollster.ui.Input;
import com.minecraftcitiesnetwork.pollster.ui.Screen;
import com.minecraftcitiesnetwork.pollster.ui.ScreenContext;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

import static com.minecraftcitiesnetwork.pollster.config.MessageKeys.*;
import static com.minecraftcitiesnetwork.pollster.ui.admin.AdminSupport.t;

/** Three steps: basics, settings, confirm. Each step passes a {@link Draft} on; nothing is written until Create. */
public final class CreateWizard {

    public record Draft(@NotNull String id, @NotNull String name, @NotNull String description,
                        boolean anonymous, boolean featured, boolean requiresPermission) {
        public static final Draft EMPTY = new Draft("", "", "", false, false, false);
    }

    private CreateWizard() {
    }

    public static @NotNull Screen basics(@NotNull AdminUi ui, @NotNull Draft draft, @Nullable Component error) {
        return AdminSupport.screen(ui, t(ui, EDITOR_WIZARD_BASICS_TITLE))
                .bodyIfPresent(error)
                .input(new Input.TextInput("survey_id", Component.text(t(ui, EDITOR_WIZARD_ID_INPUT)), draft.id(),
                        SurveyIds.MAX_LENGTH, false))
                .input(new Input.TextInput("name", Component.text(t(ui, EDITOR_LABEL_NAME)), draft.name(), AdminSupport.NAME_MAX, false))
                .input(new Input.TextInput("description", Component.text(t(ui, EDITOR_LABEL_DESCRIPTION)), draft.description(),
                        AdminSupport.DESCRIPTION_MAX, true))
                .button(Button.of(ui.style().primary(t(ui, EDITOR_COMMON_NEXT)), ctx -> {
                    Draft entered = new Draft(ctx.strippedText("survey_id"), ctx.strippedText("name"),
                            ctx.strippedText("description"), draft.anonymous(), draft.featured(),
                            draft.requiresPermission());
                    Component problem = problem(ui, entered);
                    ctx.open(problem == null ? settings(ui, entered) : basics(ui, entered, problem));
                }))
                .button(Button.of(ui.style().cancel(), ctx -> AdminListScreen.open(ui, ctx)))
                .columns(2)
                .build();
    }

    public static @NotNull Screen settings(@NotNull AdminUi ui, @NotNull Draft draft) {
        return AdminSupport.screen(ui, t(ui, EDITOR_WIZARD_SETTINGS_TITLE))
                .input(new Input.BoolInput("anonymous", Component.text(t(ui, EDITOR_WIZARD_ANONYMOUS_INPUT)),
                        draft.anonymous()))
                .input(new Input.BoolInput("featured", Component.text(t(ui, EDITOR_WIZARD_FEATURED_INPUT)),
                        draft.featured()))
                .input(new Input.BoolInput("requires_permission", Component.text(t(ui, EDITOR_LABEL_REQUIRES_PERMISSION)),
                        draft.requiresPermission()))
                .button(Button.of(ui.style().primary(t(ui, EDITOR_COMMON_NEXT)), ctx -> ctx.open(confirm(ui, withSettings(draft, ctx)))))
                .button(Button.of(ui.style().back(), ctx -> ctx.open(basics(ui, withSettings(draft, ctx), null))))
                .columns(2)
                .build();
    }

    public static @NotNull Screen confirm(@NotNull AdminUi ui, @NotNull Draft draft) {
        return AdminSupport.screen(ui, t(ui, EDITOR_WIZARD_CONFIRM_TITLE))
                .body(ui.style().label(t(ui, EDITOR_LABEL_ID), Component.text(draft.id())))
                .body(ui.style().label(t(ui, EDITOR_LABEL_NAME), Component.text(draft.name())))
                .body(ui.style().label(t(ui, EDITOR_LABEL_DESCRIPTION), Component.text(AdminSupport.truncate(draft.description(), 80))))
                .body(ui.style().label(t(ui, EDITOR_LABEL_ANONYMOUS), Component.text(AdminSupport.yesNo(ui, draft.anonymous()))))
                .body(ui.style().label(t(ui, EDITOR_LABEL_FEATURED), Component.text(AdminSupport.yesNo(ui, draft.featured()))))
                .body(ui.style().label(t(ui, EDITOR_LABEL_REQUIRES_PERMISSION), Component.text(AdminSupport.yesNo(ui, draft.requiresPermission()))))
                .button(Button.of(ui.style().primary(t(ui, EDITOR_COMMON_CREATE)), ctx -> create(ui, ctx, draft)))
                .button(Button.of(ui.style().back(), ctx -> ctx.open(settings(ui, draft))))
                .button(Button.of(ui.style().cancel(), ctx -> AdminListScreen.open(ui, ctx)))
                .columns(3)
                .build();
    }

    private static void create(AdminUi ui, ScreenContext ctx, Draft draft) {
        // Checked again here: the id may have been taken while the player sat on the confirm screen.
        Component problem = problem(ui, draft);
        if (problem != null) {
            ctx.open(basics(ui, draft, problem));
            return;
        }
        SurveyDefinition survey = new SurveyDefinition(draft.id(), draft.name(), draft.description(),
                SurveyStatus.DRAFT, draft.anonymous(), draft.featured(), draft.requiresPermission(),
                List.of(), List.of());
        AdminSupport.act(ui, ctx, () -> ui.service().create(survey),
                error -> ctx.open(AdminSupport.failure(ui, error, c -> c.open(confirm(ui, draft)))),
                ignored -> HubScreen.open(ui, ctx, draft.id()));
    }

    private static @Nullable Component problem(AdminUi ui, Draft draft) {
        Component idProblem = AdminSupport.idProblem(ui, draft.id());
        if (idProblem != null) {
            return idProblem;
        }
        // Checked here, not left to create, so a blank name stops the first step rather than the last.
        if (draft.name().isEmpty()) {
            return AdminSupport.problemError(ui, Code.NAME_REQUIRED, Map.of());
        }
        return null;
    }

    private static Draft withSettings(Draft draft, ScreenContext ctx) {
        return new Draft(draft.id(), draft.name(), draft.description(),
                Boolean.TRUE.equals(ctx.bool("anonymous")), Boolean.TRUE.equals(ctx.bool("featured")),
                Boolean.TRUE.equals(ctx.bool("requires_permission")));
    }
}
