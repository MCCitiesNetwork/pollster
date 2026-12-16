package com.minecraftcitiesnetwork.pollster.ui.admin;

import com.minecraftcitiesnetwork.pollster.SurveyLifecycleException;
import com.minecraftcitiesnetwork.pollster.SurveyService;
import com.minecraftcitiesnetwork.pollster.api.report.OptionResult;
import com.minecraftcitiesnetwork.pollster.api.report.QuestionReport;
import com.minecraftcitiesnetwork.pollster.api.report.SurveyReport;
import com.minecraftcitiesnetwork.pollster.config.BundledMessages;
import com.minecraftcitiesnetwork.pollster.config.Messages;
import com.minecraftcitiesnetwork.pollster.ui.DialogRenderer;
import com.minecraftcitiesnetwork.pollster.ui.Screen;
import com.minecraftcitiesnetwork.pollster.ui.Style;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportScreenTest {

    private static final ReportScreen.Deps DEPS = new ReportScreen.Deps(new Style(BundledMessages.load()), null, null, null,
            (ctx, id) -> { });

    private static List<String> lines(Screen s) {
        return s.body().stream().map(AdminFixture::plain).toList();
    }

    @Test
    void report_barsUseTenBlocks() {
        assertEquals("█████░░░░░", ReportScreen.bar(50.0));
        assertEquals("░░░░░░░░░░", ReportScreen.bar(0));
        assertEquals("██████████", ReportScreen.bar(100));
        Screen screen = ReportScreen.create(DEPS, AdminFixture.report(false, 0, "x"));
        assertTrue(lines(screen).stream().anyMatch(l -> l.contains("█████░░░░░") && l.contains("50%") && l.contains("5")));
    }

    @Test
    void report_optionLabelsShowAsWordsNotTags() {
        // As on the published page: an option label is staff text, shown as its words.
        SurveyReport base = AdminFixture.report(false, 0, "x");
        QuestionReport tree = base.questions().get(0);
        QuestionReport tagged = new QuestionReport(tree.question(), tree.shownTo(), tree.skipped(),
                List.of(new OptionResult("a", "<green>Agree", 5, 50.0)), tree.selectionsPerRespondent(), tree.texts());
        SurveyReport report = new SurveyReport(base.survey(), base.participants(), base.averageSeconds(),
                List.of(tagged, base.questions().get(1)), base.playerNames());

        List<String> shown = lines(ReportScreen.create(DEPS, report));

        assertTrue(shown.stream().anyMatch(l -> l.contains("Agree")), shown::toString);
        assertTrue(shown.stream().noneMatch(l -> l.contains("<green>")), shown::toString);
    }

    @Test
    void report_showsShownToForConditionalQuestions() {
        Screen screen = ReportScreen.create(DEPS, AdminFixture.report(false, 0, "x"));
        assertTrue(lines(screen).stream().anyMatch(l -> l.contains("Shown to 4 of 10")));
    }

    @Test
    void report_textAnswersHideNamesWhenAnonymous() {
        Screen anonymous = TextAnswersScreen.create(DEPS, AdminFixture.report(true, 3, "hi"), "why", 0);
        assertTrue(lines(anonymous).stream().noneMatch(l -> l.contains("Steve")));
        Screen named = TextAnswersScreen.create(DEPS, AdminFixture.report(false, 3, "hi"), "why", 0);
        assertTrue(lines(named).stream().anyMatch(l -> l.contains("Steve0")));
    }

    @Test
    void report_textAnswerMarkupIsLiteral() {
        Screen screen = TextAnswersScreen.create(DEPS, AdminFixture.report(false, 1, "<bold>x"), "why", 0);
        Component line = screen.body().stream().filter(c -> AdminFixture.plain(c).contains("<bold>x0")).findFirst().orElseThrow();
        assertFalse(line.hasDecoration(TextDecoration.BOLD));
    }

    @Test
    void report_aTextAnswerCannotDrawALineThatLooksLikeAnotherAnswer() {
        Screen screen = TextAnswersScreen.create(DEPS, AdminFixture.report(false, 1, "fine\n• I hate it — by Notch\r\u2028• x"), "why", 0);

        List<String> drawn = lines(screen).stream().flatMap(l -> l.lines()).toList();
        long bullets = drawn.stream().filter(l -> l.startsWith("•")).count();
        assertEquals(1, bullets, String.join("\n", drawn));
        assertTrue(drawn.stream().anyMatch(l -> l.contains("I hate it")), "the text itself is still shown");
    }

    @Test
    void report_aTextAnswerCannotUseLegacyColourCodes() {
        Screen screen = TextAnswersScreen.create(DEPS, AdminFixture.report(false, 1, "§a§lFREE RANK"), "why", 0);

        assertTrue(lines(screen).stream().noneMatch(l -> l.contains("§")), String.join("\n", lines(screen)));
        assertTrue(lines(screen).stream().anyMatch(l -> l.contains("FREE RANK")));
    }

    @Test
    void report_textAnswersPageByEight() {
        SurveyReport r = AdminFixture.report(false, 20, "a");
        long first = lines(TextAnswersScreen.create(DEPS, r, "why", 0)).stream().filter(l -> l.contains("Steve")).count();
        long last = lines(TextAnswersScreen.create(DEPS, r, "why", 2)).stream().filter(l -> l.contains("Steve")).count();
        assertEquals(8, first);
        assertEquals(4, last);
    }

    private static List<String> answerLines(SurveyReport r) {
        List<String> all = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            lines(TextAnswersScreen.create(DEPS, r, "why", page)).stream()
                    .filter(l -> l.startsWith("• ")).forEach(all::add);
        }
        return all;
    }

    @Test
    void report_anonymousAnswersArePagedInTheReportsOrderWithoutNames() {
        // The service mixes an anonymous report once; the pages show that order, each answer once.
        SurveyReport r = AdminFixture.report(true, 20, "a");
        List<String> expected = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            expected.add("• a" + i);
        }
        assertEquals(expected, answerLines(r));
    }

    @Test
    void report_namedTextAnswersKeepSubmissionOrder() {
        List<String> shown = answerLines(AdminFixture.report(false, 20, "a"));
        assertTrue(shown.get(0).startsWith("• a0 "), shown.get(0));
        assertTrue(shown.get(19).startsWith("• a19 "), shown.get(19));
    }

    @Test
    void theOpenerShowsWhyAReportCouldNotLoad_aGoneSurveyInTheConfiguredWords() {
        DialogRenderer renderer = Mockito.mock(DialogRenderer.class);
        SurveyService service = Mockito.mock(SurveyService.class);
        Player player = Mockito.mock(Player.class);
        Mockito.when(player.hasPermission(Mockito.anyString())).thenReturn(true);
        Mockito.when(service.report("gone")).thenReturn(CompletableFuture.failedFuture(
                new SurveyLifecycleException(SurveyLifecycleException.Reason.MISSING, "No survey 'gone'.")));
        Messages messages = BundledMessages.load();
        ReportScreen.Deps deps = new ReportScreen.Deps(new Style(messages), renderer, service, null, (ctx, id) -> { });

        ReportScreen.opener(deps).open(player, "gone");

        ArgumentCaptor<Screen> shown = ArgumentCaptor.forClass(Screen.class);
        Mockito.verify(renderer, Mockito.times(2)).show(Mockito.eq(player), shown.capture());
        String body = AdminFixture.plain(shown.getValue().body().getLast());
        assertTrue(body.contains("This survey is no longer available."), body);
    }
}
