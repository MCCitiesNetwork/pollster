package com.minecraftcitiesnetwork.pollster.ui.player;

import com.minecraftcitiesnetwork.pollster.SurveyService;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.config.MessageKeys;
import com.minecraftcitiesnetwork.pollster.session.PlayerSession;
import com.minecraftcitiesnetwork.pollster.ui.Button;
import com.minecraftcitiesnetwork.pollster.ui.Screen;
import com.minecraftcitiesnetwork.pollster.ui.ScreenContext;
import com.minecraftcitiesnetwork.pollster.ui.Screens;
import com.minecraftcitiesnetwork.pollster.ui.StaffText;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Pieces shared by the player screens: titles, the stale-button guard and screen sequencing. */
final class PlayerScreens {

    private PlayerScreens() {
    }

    /** The survey name as title; previews carry a visible marker. Names are staff text (restricted markup). */
    static @NotNull Component title(@NotNull PlayerUi ui, @NotNull SurveyDefinition survey, boolean preview) {
        Component title = ui.style().title(StaffText.render(survey.name()));
        return preview ? title.append(ui.messages().messageFor(MessageKeys.SURVEY_PREVIEW_MARKER)) : title;
    }

    /** A configurable word from messages.yml as plain text, for the dialog styles to colour. */
    static @NotNull String word(@NotNull PlayerUi ui, @NotNull String key) {
        return ui.messages().plaintextMessageFor(key);
    }

    /** The Close button: shuts the dialog and does nothing else. */
    static @NotNull Button close(@NotNull PlayerUi ui) {
        return Button.of(ui.style().secondary(word(ui, MessageKeys.SURVEY_BUTTON_CLOSE)), ScreenContext::close);
    }

    static @NotNull Screen unavailable(@NotNull PlayerUi ui) {
        return closingError(ui, MessageKeys.SURVEY_UNAVAILABLE);
    }

    /** Turns the player away from a survey they can no longer take: the error sound, then why. */
    static void refuse(@NotNull PlayerUi ui, @NotNull ScreenContext ctx) {
        refuse(ui, ctx, MessageKeys.SURVEY_UNAVAILABLE);
    }

    /** Turns the player away with the message under {@code key}, whose only button closes the dialog. */
    static void refuse(@NotNull PlayerUi ui, @NotNull ScreenContext ctx, @NotNull String key) {
        ui.sounds().error(ctx.player());
        ctx.open(closingError(ui, key));
    }

    /** An error with the message under {@code key}, whose only button closes the dialog. */
    static @NotNull Screen closingError(@NotNull PlayerUi ui, @NotNull String key) {
        return Screens.error(ui.style(), ui.messages().messageFor(key), List.of(), ScreenContext::close);
    }

    /**
     * The survey as it is now, if the player may still go on with it. A previewed survey only has
     * to still exist; a real one must also be OPEN with an unchanged file, and the player must
     * still be allowed to take it.
     */
    static @NotNull Optional<SurveyDefinition> available(@NotNull PlayerUi ui, @NotNull Player player,
                                                         @NotNull String surveyId, boolean preview) {
        return ui.service().survey(surveyId)
                .filter(survey -> preview || SurveyService.takeable(ui.service(), player, survey));
    }

    /**
     * Runs {@code action} only when the session is still the player's current one and its survey
     * is still takeable. Otherwise shows "no longer available" and changes nothing.
     */
    static void guarded(@NotNull PlayerUi ui, @NotNull PlayerSession session, @NotNull ScreenContext ctx,
                        @NotNull Runnable action) {
        UUID id = ctx.player().getUniqueId();
        if (!ui.sessions().isCurrent(id, session.token())
                || available(ui, ctx.player(), session.flow().survey().id(), session.preview()).isEmpty()) {
            refuse(ui, ctx);
            return;
        }
        ui.sessions().touch(id, ui.sessions().now());
        action.run();
    }

    /**
     * Like {@link #guarded}, but the button also belongs to one step of the flow. A second click
     * on a screen the first click already moved past (a double click races the new dialog) just
     * shows where the player is now instead of answering the next question too.
     */
    static void guardedStep(@NotNull PlayerUi ui, @NotNull PlayerSession session, @NotNull ScreenContext ctx,
                            int step, @NotNull Runnable action) {
        guarded(ui, session, ctx, () -> {
            if (session.flow().step() != step) {
                ctx.open(current(ui, session));
                return;
            }
            action.run();
        });
    }

    /** The question the flow is on, or the review once every shown question is answered. */
    static @NotNull Screen current(@NotNull PlayerUi ui, @NotNull PlayerSession session) {
        return session.flow().current().isPresent()
                ? QuestionScreen.create(ui, session, null)
                : ReviewScreen.create(ui, session);
    }
}
