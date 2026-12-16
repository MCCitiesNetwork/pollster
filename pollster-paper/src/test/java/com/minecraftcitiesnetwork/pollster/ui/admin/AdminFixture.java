package com.minecraftcitiesnetwork.pollster.ui.admin;

import com.minecraftcitiesnetwork.pollster.SurveyInvalidException;
import com.minecraftcitiesnetwork.pollster.SurveyLifecycleException;
import com.minecraftcitiesnetwork.pollster.SurveyService;
import com.minecraftcitiesnetwork.pollster.api.model.Option;
import com.minecraftcitiesnetwork.pollster.api.model.Question;
import com.minecraftcitiesnetwork.pollster.api.model.QuestionType;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyStatus;
import com.minecraftcitiesnetwork.pollster.api.report.OptionResult;
import com.minecraftcitiesnetwork.pollster.api.report.QuestionReport;
import com.minecraftcitiesnetwork.pollster.api.report.SurveyReport;
import com.minecraftcitiesnetwork.pollster.api.report.TextAnswer;
import com.minecraftcitiesnetwork.pollster.api.result.OpenResult;
import com.minecraftcitiesnetwork.pollster.api.validation.ValidationProblem;
import com.minecraftcitiesnetwork.pollster.config.BundledMessages;
import com.minecraftcitiesnetwork.pollster.config.Messages;
import com.minecraftcitiesnetwork.pollster.store.SurveyStore;
import com.minecraftcitiesnetwork.pollster.ui.Button;
import com.minecraftcitiesnetwork.pollster.ui.FakeScreenContext;
import com.minecraftcitiesnetwork.pollster.ui.Screen;
import com.minecraftcitiesnetwork.pollster.ui.Style;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.mockito.Mockito;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;

/** A real file store behind a mocked service, plus a context that records what a screen opens. */
final class AdminFixture {

    final SurveyStore store;
    final SurveyService service = Mockito.mock(SurveyService.class);
    final Messages messages = BundledMessages.load();
    final List<String> previews = new ArrayList<>();
    final List<String> reports = new ArrayList<>();
    final Map<String, Integer> counts = new HashMap<>();
    final AdminUi ui;
    final Player player = Mockito.mock(Player.class);

    AdminFixture(Path dir) {
        this.store = new SurveyStore(dir, Logger.getAnonymousLogger());
        this.messages.setMessage("editor.open-warning", "Opening locks the questions.");
        this.messages.setMessage("editor.locked", "Questions are locked.");
        this.messages.setMessage("editor.move-breaks-condition", "Move breaks <args>.");
        this.messages.setMessage("editor.key-referenced", "Key used by <args>.");
        this.messages.setMessage("editor.remove-referenced", "Referenced by <args>.");
        this.messages.setMessage("editor.duplicate-key", "Duplicate <args>.");
        this.messages.setMessage("editor.unknown-question", "Unknown <args>.");
        this.messages.setMessage("editor.read-only", "Read only.");
        this.messages.setMessage("editor.anonymous-locked", "Anonymous is draft only.");
        this.messages.setMessage("errors.survey-unavailable", "This survey is no longer available.");
        wireService();
        // Staff by default; a test about permissions takes them away.
        Mockito.when(this.player.hasPermission(anyString())).thenReturn(true);
        this.ui = new AdminUi(this.service, this.store, this.messages, new Style(this.messages),
                (p, s) -> this.previews.add(s.id()), (p, id) -> this.reports.add(id));
    }

    private void wireService() {
        Mockito.when(this.service.surveys()).thenAnswer(i -> List.copyOf(this.store.all()));
        Mockito.when(this.service.survey(anyString())).thenAnswer(i -> this.store.get(i.getArgument(0)));
        Mockito.when(this.service.lock(anyString())).thenReturn(SurveyService.SurveyLock.OK);
        Mockito.when(this.service.responseCounts())
                .thenAnswer(i -> CompletableFuture.completedFuture(new HashMap<>(this.counts)));
        Mockito.when(this.service.responseCount(anyString()))
                .thenAnswer(i -> CompletableFuture.completedFuture(this.counts.getOrDefault(i.<String>getArgument(0), 0)));
        Mockito.when(this.service.save(any())).thenAnswer(i -> {
            SurveyDefinition updated = i.getArgument(0);
            // As the real service: a closed survey does not change at all.
            boolean closed = this.store.get(updated.id()).map(s -> s.status() == SurveyStatus.CLOSED).orElse(false);
            if (closed && !this.store.get(updated.id()).orElseThrow().equals(updated)) {
                return CompletableFuture.failedFuture(new SurveyLifecycleException(
                        SurveyLifecycleException.Reason.CLOSED, "Survey '" + updated.id() + "' is closed."));
            }
            try {
                this.store.save(updated);
                return CompletableFuture.completedFuture(null);
            } catch (IllegalArgumentException e) {
                return CompletableFuture.failedFuture(e);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        Mockito.when(this.service.create(any())).thenAnswer(i -> {
            try {
                this.store.save(i.getArgument(0));
                return CompletableFuture.completedFuture(null);
            } catch (IllegalArgumentException e) {
                return CompletableFuture.failedFuture(e);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        Mockito.when(this.service.open(anyString())).thenAnswer(i -> {
            save(this.store.get(i.getArgument(0)).orElseThrow().withStatus(SurveyStatus.OPEN));
            return CompletableFuture.completedFuture(new OpenResult.Opened());
        });
        Mockito.when(this.service.close(anyString())).thenAnswer(i -> {
            save(this.store.get(i.getArgument(0)).orElseThrow().withStatus(SurveyStatus.CLOSED));
            return CompletableFuture.completedFuture(null);
        });
        Mockito.when(this.service.reopen(anyString())).thenAnswer(i -> {
            save(this.store.get(i.getArgument(0)).orElseThrow().withStatus(SurveyStatus.OPEN));
            return CompletableFuture.completedFuture(null);
        });
        Mockito.when(this.service.delete(anyString())).thenAnswer(i -> {
            try {
                this.store.delete(i.getArgument(0));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return CompletableFuture.completedFuture(null);
        });
        Mockito.when(this.service.duplicate(anyString(), anyString())).thenAnswer(i -> {
            String newId = i.getArgument(1);
            if (this.store.exists(newId)) {
                // As the service refuses it.
                return CompletableFuture.failedFuture(new SurveyInvalidException(List.of(
                        new ValidationProblem(null, ValidationProblem.Code.SURVEY_ID_TAKEN, Map.of("id", newId)))));
            }
            SurveyDefinition src = this.store.get(i.getArgument(0)).orElseThrow();
            SurveyDefinition copy = src.withId(i.getArgument(1)).withStatus(SurveyStatus.DRAFT);
            save(copy);
            return CompletableFuture.completedFuture(copy);
        });
    }

    void save(SurveyDefinition s) {
        try {
            this.store.save(s);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static Question single(String key, String... optionKeys) {
        List<Option> options = new ArrayList<>();
        for (String k : optionKeys) {
            options.add(new Option(k, k.toUpperCase()));
        }
        return new Question(key, QuestionType.SINGLE, "Question " + key, options, true, 0, 0, null);
    }

    static Question text(String key, String showIf) {
        return new Question(key, QuestionType.TEXT, "Text " + key, List.of(), false, 0, 0, showIf);
    }

    SurveyDefinition survey(String id, SurveyStatus status, Question... questions) {
        SurveyDefinition s = new SurveyDefinition(id, "Name of " + id, "Desc", status, false, false, false,
                List.of(), List.of(questions));
        save(s);
        return s;
    }

    /** A report on a choice and a text question, with {@code answers} text answers. */
    static SurveyReport report(boolean anonymous, int answers, String text) {
        Question single = new Question("tree", QuestionType.SINGLE, "Which tree?",
                List.of(new Option("a", "Alder"), new Option("b", "Birch")), true, 0, 0, null);
        Question why = new Question("why", QuestionType.TEXT, "Why?", List.of(), false, 0, 0, "tree == a");
        SurveyDefinition survey = new SurveyDefinition("poll", "Poll", "d", SurveyStatus.OPEN, anonymous, false,
                false, List.of(), List.of(single, why));
        List<TextAnswer> texts = new ArrayList<>();
        Map<UUID, String> names = new HashMap<>();
        for (int i = 0; i < answers; i++) {
            UUID player = new UUID(0, i);
            texts.add(new TextAnswer(text + i, player));
            names.put(player, "Steve" + i);
        }
        return new SurveyReport(survey, 10, OptionalDouble.of(90),
                List.of(new QuestionReport(single, 10, 0,
                                List.of(new OptionResult("a", "Alder", 5, 50.0), new OptionResult("b", "Birch", 5, 50.0)),
                                Map.of(), List.of()),
                        new QuestionReport(why, 4, 0, List.of(), Map.of(), texts)),
                // The service resolves names only for a survey that shows them.
                anonymous ? Map.of() : names);
    }

    FakeScreenContext context() {
        return new FakeScreenContext(this.player);
    }

    static String plain(Component c) {
        return PlainTextComponentSerializer.plainText().serialize(c);
    }

    static String plain(Screen s) {
        StringBuilder sb = new StringBuilder(plain(s.title()));
        s.body().forEach(b -> sb.append('\n').append(plain(b)));
        return sb.toString();
    }

    static Button button(Screen s, String labelContains) {
        return s.buttons().stream().filter(b -> plain(b.label()).contains(labelContains)).findFirst()
                .orElseThrow(() -> new AssertionError("no button containing '" + labelContains + "' in "
                        + s.buttons().stream().map(b -> plain(b.label())).toList()));
    }

    static boolean hasButton(Screen s, String labelContains) {
        return s.buttons().stream().anyMatch(b -> plain(b.label()).contains(labelContains));
    }

}
