package com.minecraftcitiesnetwork.pollster.api.report;

import com.minecraftcitiesnetwork.pollster.api.model.Option;
import com.minecraftcitiesnetwork.pollster.api.model.Question;
import com.minecraftcitiesnetwork.pollster.api.model.QuestionType;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyStatus;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReportBuilderTest {

    private static SurveyDefinition survey() {
        Question q = new Question("q", QuestionType.SINGLE, "Pick",
                List.of(new Option("a", "Alpha"), new Option("b", "Beta"), new Option("c", "Gamma")),
                false, 0, 0, null);
        return new SurveyDefinition("s", "S", "", SurveyStatus.OPEN, false, false, false, List.of(), List.of(q));
    }

    private static ReportData data(int answered, int skipped, Map<String, Integer> votes) {
        QuestionTally tally = new QuestionTally(answered, skipped, votes, Map.of(), List.of());
        return new ReportData(answered + skipped, OptionalDouble.empty(), Map.of("q", tally));
    }

    @Test
    void build_shownToIsAnsweredPlusSkipped() {
        SurveyReport report = ReportBuilder.build(survey(), data(3, 2, Map.of("a", 3)));
        assertEquals(5, report.questions().getFirst().shownTo());
        assertEquals(2, report.questions().getFirst().skipped());
    }

    @Test
    void build_percentOfShownTo() {
        SurveyReport report = ReportBuilder.build(survey(), data(1, 1, Map.of("a", 1)));
        assertEquals(50.0, report.questions().getFirst().options().getFirst().percent());
    }

    @Test
    void build_keepsZeroVoteOptionsInSurveyOrder() {
        SurveyReport report = ReportBuilder.build(survey(), data(1, 0, Map.of("b", 1)));
        List<OptionResult> options = report.questions().getFirst().options();
        assertEquals(List.of("a", "b", "c"), options.stream().map(OptionResult::key).toList());
        assertEquals(List.of(0, 1, 0), options.stream().map(OptionResult::votes).toList());
    }

    @Test
    void build_listsRemovedOptionKeysWithKeyAsLabel() {
        Map<String, Integer> votes = new LinkedHashMap<>();
        votes.put("a", 1);
        votes.put("gone", 2);
        SurveyReport report = ReportBuilder.build(survey(), data(3, 0, votes));
        OptionResult last = report.questions().getFirst().options().getLast();
        assertEquals("gone", last.key());
        assertEquals("gone (removed)", last.label());
        assertEquals(2, last.votes());
    }

    private static SurveyDefinition surveyOf(Question... questions) {
        return new SurveyDefinition("s", "S", "", SurveyStatus.OPEN, false, false, false, List.of(),
                List.of(questions));
    }

    private static Question multipleQuestion() {
        return new Question("m", QuestionType.MULTIPLE, "Pick some",
                List.of(new Option("a", "Alpha"), new Option("b", "Beta"), new Option("c", "Gamma")),
                false, 0, 0, null);
    }

    private static Question textQuestion() {
        return new Question("t", QuestionType.TEXT, "Why?", List.of(), false, 0, 0, null);
    }

    private static List<Double> percents(QuestionReport question) {
        return question.options().stream().map(OptionResult::percent).toList();
    }

    @Test
    void build_withNoResponsesReportsZeroEverywhere() {
        SurveyReport report = ReportBuilder.build(survey(), new ReportData(0, OptionalDouble.empty(), Map.of()));
        QuestionReport question = report.questions().getFirst();
        assertEquals(0, report.participants());
        assertEquals(0, question.shownTo());
        assertEquals(0, question.skipped());
        assertEquals(List.of(0, 0, 0), question.options().stream().map(OptionResult::votes).toList());
        assertEquals(List.of(0.0, 0.0, 0.0), percents(question));
    }

    @Test
    void build_neverDividesByZeroEvenWhenVotesExistWithoutRespondents() {
        // Inconsistent storage data must still give finite percentages.
        SurveyReport report = ReportBuilder.build(survey(), data(0, 0, Map.of("a", 2, "gone", 1)));
        for (OptionResult option : report.questions().getFirst().options()) {
            assertEquals(0.0, option.percent(), option.key());
        }
    }

    @Test
    void build_reportsAQuestionShownToNobodyAlongsideAnsweredOnes() {
        QuestionTally answered = new QuestionTally(4, 0, Map.of("a", 4), Map.of(), List.of());
        SurveyReport report = ReportBuilder.build(surveyOf(survey().questions().getFirst(), multipleQuestion()),
                new ReportData(4, OptionalDouble.of(12.5), Map.of("q", answered)));
        QuestionReport hidden = report.questions().get(1);
        assertEquals("m", hidden.question().key());
        assertEquals(0, hidden.shownTo());
        assertEquals(0, hidden.skipped());
        assertEquals(List.of(0.0, 0.0, 0.0), percents(hidden));
        assertEquals(100.0, report.questions().getFirst().options().getFirst().percent());
    }

    @Test
    void build_allSkippedGivesZeroPercentButCountsShownTo() {
        SurveyReport report = ReportBuilder.build(survey(), data(0, 3, Map.of()));
        QuestionReport question = report.questions().getFirst();
        assertEquals(3, question.shownTo());
        assertEquals(3, question.skipped());
        assertEquals(List.of(0.0, 0.0, 0.0), percents(question));
    }

    @Test
    void build_multiplePercentagesAreEachOfShownToAndMaySumPastOneHundred() {
        Map<String, Integer> votes = Map.of("a", 2, "b", 2, "c", 1);
        QuestionTally tally = new QuestionTally(2, 0, votes, Map.of(2, 1, 3, 1), List.of());
        SurveyReport report = ReportBuilder.build(surveyOf(multipleQuestion()),
                new ReportData(2, OptionalDouble.empty(), Map.of("m", tally)));
        QuestionReport question = report.questions().getFirst();
        assertEquals(List.of(100.0, 100.0, 50.0), percents(question));
        assertEquals(Map.of(2, 1, 3, 1), question.selectionsPerRespondent());
    }

    @Test
    void build_leavesPercentagesUnrounded() {
        SurveyReport report = ReportBuilder.build(survey(), data(3, 0, Map.of("a", 1, "b", 2)));
        List<Double> percents = percents(report.questions().getFirst());
        assertEquals(100.0 / 3, percents.get(0));
        assertEquals(200.0 / 3, percents.get(1));
    }

    @Test
    void build_skippedRespondentsLowerThePercentage() {
        SurveyReport report = ReportBuilder.build(survey(), data(1, 3, Map.of("a", 1)));
        assertEquals(25.0, report.questions().getFirst().options().getFirst().percent());
    }

    @Test
    void build_removedOptionsFollowCurrentOnesInStorageOrderWithPercentages() {
        Map<String, Integer> votes = new LinkedHashMap<>();
        votes.put("zeta", 1);
        votes.put("b", 1);
        votes.put("alpha", 2);
        SurveyReport report = ReportBuilder.build(survey(), data(4, 0, votes));
        List<OptionResult> options = report.questions().getFirst().options();
        assertEquals(List.of("a", "b", "c", "zeta", "alpha"), options.stream().map(OptionResult::key).toList());
        assertEquals(List.of(0, 1, 0, 1, 2), options.stream().map(OptionResult::votes).toList());
        assertEquals(List.of(0.0, 25.0, 0.0, 25.0, 50.0), percents(report.questions().getFirst()));
        assertEquals("zeta (removed)", options.get(3).label());
    }

    @Test
    void build_usesCurrentLabelsForCurrentOptions() {
        SurveyReport report = ReportBuilder.build(survey(), data(1, 0, Map.of("a", 1)));
        assertEquals(List.of("Alpha", "Beta", "Gamma"),
                report.questions().getFirst().options().stream().map(OptionResult::label).toList());
    }

    @Test
    void build_textQuestionHasNoOptionsAndKeepsItsAnswers() {
        TextAnswer answer = new TextAnswer("Because", UUID.fromString("00000000-0000-0000-0000-000000000001"));
        QuestionTally tally = new QuestionTally(1, 1, Map.of(), Map.of(), List.of(answer));
        SurveyReport report = ReportBuilder.build(surveyOf(textQuestion()),
                new ReportData(2, OptionalDouble.empty(), Map.of("t", tally)));
        QuestionReport question = report.questions().getFirst();
        assertEquals(List.of(), question.options());
        assertEquals(List.of(answer), question.texts());
        assertEquals(2, question.shownTo());
    }

    @Test
    void build_yesNoQuestionListsYesThenNo() {
        Question yesNo = new Question("yn", QuestionType.YES_NO, "Sure?", List.of(), false, 0, 0, null);
        QuestionTally tally = new QuestionTally(2, 0, Map.of("no", 2), Map.of(), List.of());
        SurveyReport report = ReportBuilder.build(surveyOf(yesNo),
                new ReportData(2, OptionalDouble.empty(), Map.of("yn", tally)));
        QuestionReport question = report.questions().getFirst();
        assertEquals(List.of("yes", "no"), question.options().stream().map(OptionResult::key).toList());
        assertEquals(List.of(0.0, 100.0), percents(question));
    }

    @Test
    void build_keepsSurveyOrderAndDropsTalliesForRemovedQuestions() {
        QuestionTally orphan = new QuestionTally(5, 0, Map.of("x", 5), Map.of(), List.of());
        SurveyReport report = ReportBuilder.build(surveyOf(textQuestion(), multipleQuestion()),
                new ReportData(5, OptionalDouble.empty(), Map.of("deleted", orphan)));
        assertEquals(List.of("t", "m"), report.questions().stream().map(q -> q.question().key()).toList());
    }

    @Test
    void build_passesParticipantsAndAverageThroughWithoutNames() {
        SurveyReport report = ReportBuilder.build(survey(), new ReportData(7, OptionalDouble.of(42.0), Map.of()));
        assertEquals(7, report.participants());
        assertEquals(OptionalDouble.of(42.0), report.averageSeconds());
        assertEquals(Map.of(), report.playerNames());
    }
}
