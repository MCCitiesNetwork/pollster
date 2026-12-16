package com.minecraftcitiesnetwork.pollster.ui.player;

import com.minecraftcitiesnetwork.pollster.api.event.SurveyCompletedEvent;
import com.minecraftcitiesnetwork.pollster.api.event.SurveySubmitEvent;
import com.minecraftcitiesnetwork.pollster.api.flow.Answer;
import com.minecraftcitiesnetwork.pollster.api.model.Option;
import com.minecraftcitiesnetwork.pollster.api.model.Question;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.result.SubmitResult;
import com.minecraftcitiesnetwork.pollster.config.MessageKeys;
import com.minecraftcitiesnetwork.pollster.session.PlayerSession;
import com.minecraftcitiesnetwork.pollster.ui.Button;
import com.minecraftcitiesnetwork.pollster.ui.PlayerText;
import com.minecraftcitiesnetwork.pollster.ui.Screen;
import com.minecraftcitiesnetwork.pollster.ui.ScreenContext;
import com.minecraftcitiesnetwork.pollster.ui.Screens;
import com.minecraftcitiesnetwork.pollster.ui.StaffText;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Lists every shown question with the answer given, then Submit, Back or Cancel. */
public final class ReviewScreen {

    private static final int BUTTON_WIDTH = 100;

    private ReviewScreen() {
    }

    public static @NotNull Screen create(@NotNull PlayerUi ui, @NotNull PlayerSession session) {
        SurveyDefinition survey = session.flow().survey();
        int step = session.flow().step();
        Screen.Builder builder = Screen.builder(PlayerScreens.title(ui, survey, session.preview()));
        builder.body(ui.messages().messageFor(MessageKeys.SURVEY_REVIEW_INTRO));
        for (Map.Entry<String, Answer> entry : session.flow().answers().entrySet()) {
            Optional<Question> question = survey.question(entry.getKey());
            if (question.isEmpty()) {
                continue;
            }
            // Question text and option labels are staff text (restricted markup); a player's typed
            // answer is never parsed, so markup in it shows up literally.
            builder.body(ui.style().label(StaffText.render(question.get().text()),
                    describe(ui, question.get(), entry.getValue())));
        }
        builder.button(new Button(ui.style().primary(PlayerScreens.word(ui, MessageKeys.SURVEY_BUTTON_SUBMIT)), null, BUTTON_WIDTH, ctx -> submit(ui, session, ctx, step)));
        builder.button(new Button(ui.style().secondary(PlayerScreens.word(ui, MessageKeys.SURVEY_BUTTON_BACK)), null, BUTTON_WIDTH, ctx ->
                PlayerScreens.guardedStep(ui, session, ctx, step, () -> {
                    session.flow().back();
                    ctx.open(PlayerScreens.current(ui, session));
                })));
        builder.button(new Button(ui.style().secondary(PlayerScreens.word(ui, MessageKeys.SURVEY_BUTTON_CANCEL)), null, BUTTON_WIDTH, ctx ->
                PlayerScreens.guarded(ui, session, ctx, () -> {
                    ui.sessions().end(ctx.player().getUniqueId());
                    ctx.player().sendMessage(ui.messages().messageFor(MessageKeys.SURVEY_CANCELLED));
                    ctx.close();
                })));
        builder.columns(3);
        return builder.build();
    }

    private static Component describe(PlayerUi ui, Question question, Answer answer) {
        return switch (answer) {
            case Answer.Choice choice -> labelOf(question, choice.optionKey());
            case Answer.Choices choices -> Component.join(JoinConfiguration.commas(true),
                    choices.optionKeys().stream().map(key -> labelOf(question, key)).toList());
            case Answer.Text text -> Component.text(PlayerText.forDisplay(text.value()));
            case Answer.Skipped skipped -> ui.messages().messageFor(MessageKeys.SURVEY_REVIEW_SKIPPED);
        };
    }

    private static Component labelOf(Question question, String key) {
        for (Option option : question.options()) {
            if (option.key().equals(key)) {
                return StaffText.render(option.label());
            }
        }
        return Component.text(key);
    }

    // A Submit belongs to the review it was on: replayed after the player went back and changed an
    // answer, it would save answers this review never showed.
    private static void submit(PlayerUi ui, PlayerSession session, ScreenContext ctx, int step) {
        PlayerScreens.guardedStep(ui, session, ctx, step, () -> {
            // A permission gained while on the review can show a question the player was never
            // asked: ask it now rather than let the save be refused.
            if (session.flow().returnToUnanswered()) {
                ctx.open(PlayerScreens.current(ui, session));
                return;
            }
            Player player = ctx.player();
            SurveyDefinition survey = session.flow().survey();
            if (session.preview()) {
                ui.sessions().end(player.getUniqueId());
                ui.sounds().finish(player);
                ctx.open(ThanksScreen.create(ui, survey, true));
                return;
            }
            // Two quick clicks both reach here before the first save returns; only one may proceed.
            if (!session.submitting().compareAndSet(false, true)) {
                return;
            }
            SurveySubmitEvent event = new SurveySubmitEvent(player, survey, session.flow().answers());
            ui.events().accept(event);
            if (event.isCancelled()) {
                session.submitting().set(false);
                errorBackToReview(ui, session, ctx, MessageKeys.SURVEY_SUBMIT_CANCELLED);
                return;
            }
            ctx.open(Screens.loading(PlayerScreens.title(ui, survey, false),
                    ui.messages().messageFor(MessageKeys.SURVEY_SAVING)));
            ui.service().submit(session.flow(), player.getUniqueId())
                    .whenComplete((result, failure) -> finish(ui, session, ctx, result, failure));
        });
    }

    /** The error sound, then the message under {@code key} with one button back to this review. */
    private static void errorBackToReview(PlayerUi ui, PlayerSession session, ScreenContext ctx, String key) {
        ui.sounds().error(ctx.player());
        ctx.open(Screens.error(ui.style(), ui.messages().messageFor(key), List.of(), back -> back.open(create(ui, session))));
    }

    /**
     * Runs on the main thread: the service completes its futures there. The player may have left
     * the loading screen and started another survey meanwhile: then the save still counts (rewards
     * and events run), but this survey's screens and sounds stay out of the new one's way.
     */
    private static void finish(PlayerUi ui, PlayerSession session, ScreenContext ctx, SubmitResult result,
                               Throwable failure) {
        Player player = ctx.player();
        SurveyDefinition survey = session.flow().survey();
        boolean replaced = ui.sessions().replaced(player.getUniqueId(), session.token());
        if (failure != null || result == null) {
            session.submitting().set(false);
            if (!replaced) {
                errorBackToReview(ui, session, ctx, MessageKeys.SURVEY_SUBMIT_FAILED);
            }
            return;
        }
        // Saved or refused, the database has settled this session.
        ui.sessions().end(player.getUniqueId(), session.token());
        if (result instanceof SubmitResult.Saved saved) {
            ui.rewards().run(player, survey);
            ui.events().accept(new SurveyCompletedEvent(player, survey, saved.responseId()));
        }
        if (replaced) {
            return;
        }
        switch (result) {
            case SubmitResult.Saved _ -> {
                ui.sounds().finish(player);
                ctx.open(ThanksScreen.create(ui, survey, false));
            }
            case SubmitResult.AlreadyResponded _ -> PlayerScreens.refuse(ui, ctx, MessageKeys.SURVEY_ALREADY_RESPONDED);
            case SubmitResult.SurveyNotOpen _, SubmitResult.ContentChanged _ -> PlayerScreens.refuse(ui, ctx);
        }
    }
}
