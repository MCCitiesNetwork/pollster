package com.minecraftcitiesnetwork.pollster.ui.admin;

import com.minecraftcitiesnetwork.pollster.api.condition.ConditionParseException;
import com.minecraftcitiesnetwork.pollster.api.condition.ConditionParser;
import com.minecraftcitiesnetwork.pollster.api.model.Option;
import com.minecraftcitiesnetwork.pollster.api.model.Question;
import com.minecraftcitiesnetwork.pollster.api.model.QuestionType;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyIds;
import com.minecraftcitiesnetwork.pollster.api.text.CodePoints;
import com.minecraftcitiesnetwork.pollster.api.validation.ValidationProblem.Code;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static com.minecraftcitiesnetwork.pollster.config.MessageKeys.*;
import static com.minecraftcitiesnetwork.pollster.ui.admin.AdminSupport.t;
import static com.minecraftcitiesnetwork.pollster.ui.admin.AdminSupport.v;

/**
 * Edits one question. The form is held in memory until Save: a question that is not valid yet (a
 * choice question with no options) cannot be written to the file, so the option screens work on the
 * pending question too and Save persists it.
 */
public final class QuestionEditScreen {

    private static final int KEY_MAX = SurveyIds.MAX_LENGTH;
    private static final int TEXT_MAX = 300;
    private static final int CONDITION_MAX = 500;

    private QuestionEditScreen() {
    }

    public static @NotNull Screen create(@NotNull AdminUi ui, @NotNull SurveyDefinition s, @NotNull Question q,
                                         @Nullable Component error) {
        // A question that is already in the file is edited in place; anything else is a new question.
        String originalKey = s.question(q.key()).isPresent() ? q.key() : null;
        return create(ui, s, originalKey, q, error);
    }

    /**
     * @param originalKey the key the question has in the file, or null for a question not saved yet;
     *                    it differs from {@code q.key()} while the admin is renaming
     */
    public static @NotNull Screen create(@NotNull AdminUi ui, @NotNull SurveyDefinition s,
                                         @Nullable String originalKey, @NotNull Question q,
                                         @Nullable Component error) {
        if (!s.status().contentEditable()) {
            return readOnly(ui, s, q);
        }
        Screen.Builder b = titled(ui, q);
        b.bodyIfPresent(error);
        b.input(new Input.TextInput("key", Component.text(t(ui, EDITOR_QUESTION_KEY_INPUT)), q.key(), KEY_MAX, false));
        b.input(new Input.TextInput("text", Component.text(t(ui, EDITOR_QUESTION_TEXT_INPUT)), q.text(), TEXT_MAX, false));
        b.input(new Input.ChoiceInput("type", Component.text(t(ui, EDITOR_LABEL_TYPE)), typeOptions(), q.type().name()));
        b.input(new Input.BoolInput("required", Component.text(t(ui, EDITOR_LABEL_REQUIRED)), q.required()));
        int count = q.options().size();
        if (q.type() == QuestionType.MULTIPLE && count > 0) {
            b.input(new Input.RangeInput("min", Component.text(t(ui, EDITOR_QUESTION_MIN_INPUT)), 0, count, 1,
                    Math.min(q.min(), count)));
            b.input(new Input.RangeInput("max", Component.text(t(ui, EDITOR_QUESTION_MAX_INPUT)), 0, count, 1,
                    q.effectiveMax()));
        }
        b.input(new Input.TextInput("condition", Component.text(t(ui, EDITOR_QUESTION_CONDITION_INPUT)),
                q.showIf() == null ? "" : q.showIf(), CONDITION_MAX, false));

        if (q.type().takesOptions()) {
            b.button(Button.of(AdminSupport.valued(ui, t(ui, EDITOR_LABEL_OPTIONS), "(" + count + ")"),
                    ctx -> openOptions(ui, ctx, s, originalKey, q)));
        }
        b.button(Button.of(ui.style().primary(t(ui, EDITOR_COMMON_SAVE)), ctx -> save(ui, ctx, s, originalKey, q)));
        if (originalKey != null) {
            b.button(Button.of(ui.style().edit(t(ui, EDITOR_QUESTION_MOVE_UP)), ctx -> move(ui, ctx, s, originalKey, -1)));
            b.button(Button.of(ui.style().edit(t(ui, EDITOR_QUESTION_MOVE_DOWN)), ctx -> move(ui, ctx, s, originalKey, 1)));
            b.button(Button.of(ui.style().danger(t(ui, EDITOR_QUESTION_DELETE)), ctx -> ctx.open(Screens.confirm(ui.style(),
                    t(ui, EDITOR_QUESTION_DELETE_TITLE),
                    Component.text(t(ui, EDITOR_QUESTION_DELETE_BODY, v("key", originalKey)), NamedTextColor.GRAY),
                    c -> delete(ui, c, s, originalKey, q), c -> c.open(create(ui, s, originalKey, q, null))))));
        }
        b.button(Button.of(ui.style().back(), ctx -> ctx.open(QuestionListScreen.create(ui, s))));
        return b.columns(2).build();
    }

    private static Screen readOnly(AdminUi ui, SurveyDefinition s, Question q) {
        Screen.Builder b = titled(ui, q);
        b.body(Component.text(t(ui, EDITOR_QUESTIONS_LOCKED_NOTE), NamedTextColor.GRAY));
        b.body(ui.style().label(t(ui, EDITOR_LABEL_KEY), Component.text(q.key())));
        b.body(ui.style().label(t(ui, EDITOR_LABEL_TEXT), StaffText.render(q.text())));
        b.body(ui.style().label(t(ui, EDITOR_LABEL_TYPE), Component.text(q.type().name())));
        b.body(ui.style().label(t(ui, EDITOR_LABEL_REQUIRED),
                Component.text(AdminSupport.yesNo(ui, q.required()))));
        if (q.type() == QuestionType.MULTIPLE) {
            b.body(ui.style().label(t(ui, EDITOR_LABEL_SELECTIONS),
                    Component.text(t(ui, EDITOR_QUESTION_SELECTION_RANGE, v("min", q.min()), v("max", q.effectiveMax())))));
        }
        for (Option option : q.options()) {
            b.body(AdminSupport.optionBullet(ui, option));
        }
        b.body(ui.style().label(t(ui, EDITOR_LABEL_CONDITION),
                Component.text(q.showIf() == null ? t(ui, EDITOR_COMMON_NONE) : q.showIf())));
        b.button(Button.of(ui.style().back(), ctx -> ctx.open(QuestionListScreen.create(ui, s))));
        return b.build();
    }

    private static List<Map.Entry<String, Component>> typeOptions() {
        List<Map.Entry<String, Component>> options = new ArrayList<>();
        for (QuestionType type : QuestionType.values()) {
            options.add(Map.entry(type.name(), Component.text(type.name())));
        }
        return options;
    }

    /** The question as the form now shows it; options and unsubmitted values come from {@code base}. */
    private static Question readForm(ScreenContext ctx, Question base) {
        String key = strip(ctx.text("key"), base.key());
        String text = strip(ctx.text("text"), base.text());
        QuestionType type = base.type();
        String typeName = ctx.text("type");
        if (typeName != null) {
            // Only a type typeOptions() offered gets here: DialogRenderer drops any other.
            type = QuestionType.valueOf(typeName);
        }
        Boolean required = ctx.bool("required");
        String condition = ctx.text("condition");
        String showIf = condition == null ? base.showIf() : (CodePoints.isBlank(condition) ? null : CodePoints.strip(condition));

        List<Option> options = type.takesOptions() ? base.options() : List.of();
        int min = 0;
        int max = 0;
        if (type == QuestionType.MULTIPLE) {
            Float submittedMin = ctx.number("min");
            Float submittedMax = ctx.number("max");
            min = submittedMin != null ? Math.round(submittedMin) : base.min();
            max = submittedMax != null ? Math.round(submittedMax) : base.max();
        }
        return new Question(key, type, text, options, required == null ? base.required() : required,
                min, max, showIf);
    }

    private static String strip(@Nullable String value, String fallback) {
        return value == null ? fallback : CodePoints.strip(value);
    }

    private static void openOptions(AdminUi ui, ScreenContext ctx, SurveyDefinition s, @Nullable String originalKey,
                                    Question base) {
        Question pending = readForm(ctx, base);
        if (pending.type().takesOptions()) {
            ctx.open(OptionListScreen.create(ui, s, originalKey, pending, null));
        } else {
            ctx.open(create(ui, s, originalKey, pending, ui.style().error(t(ui, EDITOR_QUESTION_OPTIONS_NOT_APPLICABLE))));
        }
    }

    private static void save(AdminUi ui, ScreenContext ctx, SurveyDefinition s, @Nullable String originalKey,
                             Question base) {
        Question q = readForm(ctx, base);
        Consumer<Component> back = error -> ctx.open(create(ui, s, originalKey, q, error));
        if (q.showIf() != null) {
            try {
                ConditionParser.parse(q.showIf());
            } catch (ConditionParseException e) {
                // The exception text carries the column, which is what lets the admin find the typo.
                back.accept(AdminSupport.problemError(ui, Code.SHOW_IF_INVALID,
                        Map.of("reason", String.valueOf(e.getMessage()))));
                return;
            }
        }
        if (q.type().takesOptions() && q.options().isEmpty()) {
            ctx.open(OptionListScreen.create(ui, s, originalKey, q, null));
            return;
        }
        persist(ui, ctx, s, originalKey, q, back, fresh -> ctx.open(QuestionListScreen.create(ui, fresh)));
    }

    /**
     * Applies the question to the survey as it is in the file now, saves it, and calls {@code onSaved}
     * with the saved survey. A refusal or a failed save goes to {@code onError} as an inline message.
     */
    static void persist(AdminUi ui, ScreenContext ctx, SurveyDefinition s, @Nullable String originalKey, Question q,
                        Consumer<Component> onError, Consumer<SurveyDefinition> onSaved) {
        SurveyDefinition base = current(ui, s);
        QuestionEdits.EditResult result = originalKey == null ? QuestionEdits.add(base, q)
                : QuestionEdits.replace(base, originalKey, q);
        saveResult(ui, ctx, result, onError, onSaved);
    }

    /** The editable and read-only views share one title: the question's key. */
    private static Screen.Builder titled(AdminUi ui, Question q) {
        return AdminSupport.screen(ui, t(ui, EDITOR_QUESTION_TITLE, v("key", AdminSupport.truncate(q.key(), 30))));
    }

    /** {@code s} as its file is now, or {@code s} itself if the file is gone. */
    private static SurveyDefinition current(AdminUi ui, SurveyDefinition s) {
        return ui.service().survey(s.id()).orElse(s);
    }

    private static void saveResult(AdminUi ui, ScreenContext ctx, QuestionEdits.EditResult result,
                                   Consumer<Component> onError, Consumer<SurveyDefinition> onSaved) {
        switch (result) {
            case QuestionEdits.Rejected rejected -> onError.accept(AdminSupport.rejection(ui, rejected));
            case QuestionEdits.Ok ok -> AdminSupport.act(ui, ctx, () -> ui.service().save(ok.s()),
                    error -> onError.accept(AdminSupport.reason(ui, error)),
                    ignored -> onSaved.accept(current(ui, ok.s())));
        }
    }

    private static void move(AdminUi ui, ScreenContext ctx, SurveyDefinition s, String key, int delta) {
        SurveyDefinition base = current(ui, s);
        saveResult(ui, ctx, QuestionEdits.move(base, key, delta), error -> questionOrList(ui, ctx, base, key, error),
                fresh -> questionOrList(ui, ctx, fresh, key, null));
    }

    /** The question's form, or the list if another admin removed the question meanwhile. */
    private static void questionOrList(AdminUi ui, ScreenContext ctx, SurveyDefinition s, String key,
                                       @Nullable Component error) {
        s.question(key).ifPresentOrElse(q -> ctx.open(create(ui, s, key, q, error)),
                () -> ctx.open(QuestionListScreen.create(ui, s)));
    }

    private static void delete(AdminUi ui, ScreenContext ctx, SurveyDefinition s, String key, Question q) {
        SurveyDefinition base = current(ui, s);
        saveResult(ui, ctx, QuestionEdits.remove(base, key),
                error -> ctx.open(create(ui, base, key, q, error)),
                fresh -> ctx.open(QuestionListScreen.create(ui, fresh)));
    }
}
