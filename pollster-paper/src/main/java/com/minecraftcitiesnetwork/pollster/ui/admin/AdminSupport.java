package com.minecraftcitiesnetwork.pollster.ui.admin;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.pollster.Failures;
import com.minecraftcitiesnetwork.pollster.Permissions;
import com.minecraftcitiesnetwork.pollster.SurveyInvalidException;
import com.minecraftcitiesnetwork.pollster.SurveyService;
import com.minecraftcitiesnetwork.pollster.api.model.Option;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyIds;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyStatus;
import com.minecraftcitiesnetwork.pollster.api.validation.ValidationProblem;
import com.minecraftcitiesnetwork.pollster.api.validation.ValidationProblem.Code;
import com.minecraftcitiesnetwork.pollster.config.MessageKeys;
import com.minecraftcitiesnetwork.pollster.ui.Button;
import com.minecraftcitiesnetwork.pollster.ui.Screen;
import com.minecraftcitiesnetwork.pollster.ui.ScreenContext;
import com.minecraftcitiesnetwork.pollster.ui.Screens;
import com.minecraftcitiesnetwork.pollster.ui.StaffText;
import com.minecraftcitiesnetwork.pollster.ui.Style;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import static com.minecraftcitiesnetwork.pollster.config.MessageKeys.*;

/** Small helpers shared by the admin screens. */
final class AdminSupport {

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    /** Wide enough for "id · Name [STATUS] · n responses". */
    static final int WIDE = 300;
    static final int NARROW = 40;

    /** The longest survey name and description the editors accept. */
    static final int NAME_MAX = 100;
    static final int DESCRIPTION_MAX = 500;

    private AdminSupport() {
    }

    /** A message from messages.yml as plain text; see {@link Style#text}. */
    static @NotNull String t(@NotNull AdminUi ui, @NotNull String key, @NotNull TagResolver... placeholders) {
        return ui.style().text(key, placeholders);
    }

    /** A placeholder whose value is inserted as literal text, never parsed as markup. */
    static @NotNull TagResolver v(@NotNull String name, @NotNull Object value) {
        return MessageContainer.value(name, String.valueOf(value));
    }

    /**
     * Staff text (a survey name, question text, option label) as one plain line of at most
     * {@code max} characters, for titles and list rows: read as the game shows it, then shortened,
     * so a tag is never cut in half.
     */
    static @NotNull String staffLine(@NotNull String text, int max) {
        return truncate(StaffText.plain(text), max);
    }

    static @NotNull String truncate(@NotNull String s, int max) {
        String oneLine = oneLine(s);
        return oneLine.length() <= max ? oneLine : oneLine.substring(0, max - 1) + "…";
    }

    /** {@code s} on one line: every run of whitespace, line breaks included, becomes one space. */
    static @NotNull String oneLine(@NotNull String s) {
        return WHITESPACE.matcher(s).replaceAll(" ").strip();
    }

    /** A read-only option line, {@code • key: label}, with the staff-written label shown as its words. */
    static @NotNull Component optionBullet(@NotNull AdminUi ui, @NotNull Option option) {
        return Component.text(t(ui, EDITOR_COMMON_BULLET, v("key", option.key()), v("label", StaffText.plain(option.label()))),
                NamedTextColor.GRAY);
    }

    static @NotNull Button wide(@NotNull Component label, @NotNull Consumer<ScreenContext> onClick) {
        return new Button(label, null, WIDE, onClick);
    }

    static @NotNull Button narrow(@NotNull Component label, @NotNull Consumer<ScreenContext> onClick) {
        return new Button(label, null, NARROW, onClick);
    }

    /** A yellow button label with its current value after it in gray, as the manager hubs do. */
    static @NotNull Component valued(@NotNull AdminUi ui, @NotNull String name, @NotNull String value) {
        return valued(ui, name, value, true);
    }

    /** As above; an inactive field (locked by the survey's status) uses the gray secondary style. */
    static @NotNull Component valued(@NotNull AdminUi ui, @NotNull String name, @NotNull String value,
                                     boolean active) {
        Component label = active ? ui.style().edit(name) : ui.style().secondary(name);
        return label.append(Component.text(" " + truncate(value, 32), NamedTextColor.GRAY));
    }

    /**
     * Starts an editor screen, which needs {@code pollster.admin} to be seen or clicked, so a player
     * demoted while the dialog is open, or who reached it another way, changes nothing. Confirm and
     * error screens opened from it inherit that requirement (see {@link Screen#inheriting}).
     */
    static @NotNull Screen.Builder screen(@NotNull AdminUi ui, @NotNull String title) {
        return guarded(ui, ui.style().title(title));
    }

    /** As {@link #screen(AdminUi, String)}, for a title that is already a component (staff-written text). */
    static @NotNull Screen.Builder screen(@NotNull AdminUi ui, @NotNull Component title) {
        return guarded(ui, ui.style().title(title));
    }

    private static Screen.Builder guarded(AdminUi ui, Component styledTitle) {
        return Screen.builder(styledTitle)
                .requiring(new Screen.Requirement(Permissions.ADMIN, ui.style()::noPermission));
    }

    static @NotNull Screen loading(@NotNull AdminUi ui) {
        return Screens.loading(ui.style(), t(ui, EDITOR_COMMON_WORKING));
    }

    /** A message from messages.yml, shown with an OK button. */
    static @NotNull Screen notice(@NotNull AdminUi ui, @NotNull String title, @NotNull Component message,
                                  @NotNull Consumer<ScreenContext> onOk) {
        return screen(ui, title).body(message)
                .button(Button.of(ui.style().ok(), onOk)).build();
    }

    static @NotNull Screen unavailable(@NotNull AdminUi ui, @NotNull Consumer<ScreenContext> onOk) {
        return surveyNotice(ui, SURVEY_UNAVAILABLE, onOk);
    }

    /** A notice titled "Survey" that shows the message under {@code key}. */
    static @NotNull Screen surveyNotice(@NotNull AdminUi ui, @NotNull String key, @NotNull Consumer<ScreenContext> onOk) {
        return notice(ui, t(ui, EDITOR_COMMON_SURVEY), ui.messages().messageFor(key), onOk);
    }

    /** Runs {@code action} with the survey as its file is now; a survey that is gone says so, then returns to the list. */
    static void withSurvey(@NotNull AdminUi ui, @NotNull ScreenContext ctx, @NotNull String id,
                           @NotNull Consumer<SurveyDefinition> action) {
        ui.service().survey(id).ifPresentOrElse(action,
                () -> ctx.open(unavailable(ui, c -> AdminListScreen.open(ui, c))));
    }

    /**
     * Shows the loading notice and runs {@code call}; a failure goes to {@code onFail} and a result to
     * {@code done}. Both run where the service completes its futures: on the main thread.
     */
    static <T> void act(@NotNull AdminUi ui, @NotNull ScreenContext ctx, @NotNull Supplier<CompletableFuture<T>> call,
                        @NotNull Consumer<Throwable> onFail, @NotNull Consumer<T> done) {
        ctx.open(loading(ui));
        call.get().whenComplete((result, error) -> {
            if (error != null) {
                onFail.accept(error);
                return;
            }
            done.accept(result);
        });
    }

    /** Why {@code id} cannot name a new survey, as an error line, or null when it can. */
    static @Nullable Component idProblem(@NotNull AdminUi ui, @NotNull String id) {
        if (!SurveyIds.isValidSlug(id)) {
            return problemError(ui, Code.SURVEY_ID_INVALID, Map.of("id", id));
        }
        if (ui.store().exists(id)) {
            return problemError(ui, Code.SURVEY_ID_TAKEN, Map.of("id", id));
        }
        return null;
    }

    /**
     * Whether to warn that a survey's file no longer matches what players answered. A draft has no
     * stored content to differ from, so only a survey whose content is fixed can be locked.
     */
    static boolean showsLockWarning(@NotNull SurveyStatus status, @NotNull SurveyService.SurveyLock lock) {
        return !status.contentEditable() && lock != SurveyService.SurveyLock.OK;
    }

    /** The configured yes or no. */
    static @NotNull String yesNo(@NotNull AdminUi ui, boolean value) {
        return t(ui, value ? EDITOR_COMMON_ANSWER_YES : EDITOR_COMMON_ANSWER_NO);
    }

    /**
     * An error screen. A lifecycle refusal shows its messages.yml text, a refused definition each of
     * its problems, and anything else its one-line description.
     */
    static @NotNull Screen failure(@NotNull AdminUi ui, @NotNull Throwable cause, @NotNull Consumer<ScreenContext> onOk) {
        String refusal = Failures.refusalKey(cause);
        List<Component> details = refusal != null ? List.of(ui.messages().messageFor(refusal))
                : lines(ui, Failures.cause(cause)).stream().<Component>map(Component::text).toList();
        return Screens.error(ui.style(), t(ui, EDITOR_COMMON_COULD_NOT_SAVE), details, onOk);
    }

    /** A refused save, shown above an input: as {@link #failure}, with one problem per line. */
    static @NotNull Component reason(@NotNull AdminUi ui, @NotNull Throwable error) {
        String refusal = Failures.refusalKey(error);
        return refusal != null ? ui.messages().messageFor(refusal)
                : ui.style().error(String.join("\n", lines(ui, Failures.cause(error))));
    }

    /** A failure that is not a lifecycle refusal, as lines: each problem of a refused definition, or its description. */
    private static List<String> lines(AdminUi ui, Throwable t) {
        return t instanceof SurveyInvalidException invalid
                ? invalid.problems().stream().map(p -> problemLine(ui, p)).toList()
                : List.of(Failures.describe(t));
    }

    /** The problems that stop a survey from being opened or previewed, as readable lines. */
    static @NotNull List<String> problems(@NotNull AdminUi ui, @NotNull SurveyDefinition s) {
        return SurveyService.openProblems(s).stream().map(p -> problemLine(ui, p)).toList();
    }

    /**
     * One problem in the configured wording (editor.problem.*), naming its question when it has one.
     * Editors that catch a problem before anything is saved build a {@link ValidationProblem} too, so
     * its values are always checked against the code. Values are staff-written: each goes in as literal text.
     */
    static @NotNull String problemLine(@NotNull AdminUi ui, @NotNull ValidationProblem p) {
        TagResolver[] values = p.values().entrySet().stream().map(e -> v(e.getKey(), e.getValue()))
                .toArray(TagResolver[]::new);
        String text = t(ui, MessageKeys.problem(p.code()), values);
        return p.questionKey() == null ? text
                : t(ui, EDITOR_COMMON_QUESTION_PROBLEM, v("key", p.questionKey()), v("message", text));
    }

    /**
     * A problem an editor catches before anything is saved, as an error line in the configured
     * wording. It is built as a {@link ValidationProblem}, so wrong or missing values fail at once.
     */
    static @NotNull Component problemError(@NotNull AdminUi ui, @NotNull Code code, @NotNull Map<String, String> values) {
        return ui.style().error(problemLine(ui, new ValidationProblem(null, code, values)));
    }

    static @NotNull Screen problemsScreen(@NotNull AdminUi ui, @NotNull List<String> problems,
                                          @NotNull Consumer<ScreenContext> onOk) {
        List<Component> details = problems.stream().<Component>map(Component::text).toList();
        return Screens.error(ui.style(), t(ui, EDITOR_COMMON_HAS_PROBLEMS), details, onOk);
    }

    static @NotNull Component rejection(@NotNull AdminUi ui, @NotNull QuestionEdits.Rejected rejected) {
        return ui.messages().messageFor(rejected.messageKey(),
                MessageContainer.value("args", String.join(", ", rejected.args())));
    }
}
