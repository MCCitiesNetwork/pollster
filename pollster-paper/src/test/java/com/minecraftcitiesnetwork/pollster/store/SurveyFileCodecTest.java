package com.minecraftcitiesnetwork.pollster.store;

import com.minecraftcitiesnetwork.pollster.api.model.QuestionType;
import com.minecraftcitiesnetwork.pollster.api.model.Reward;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyDefinition;
import com.minecraftcitiesnetwork.pollster.api.model.SurveyStatus;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

/**
 * A hand-edited survey file is refused when it says something the codec would otherwise ignore or
 * guess at: a typo'd key or an unreadable value would silently change the survey.
 */
class SurveyFileCodecTest {

    private static final String QUESTION = """
            questions:
              - key: colour
                type: SINGLE
                text: "Favourite colour?"
                options:
                  - { key: red, label: "Red" }
                  - { key: blue, label: "Blue" }
            """;

    private static SurveyDefinition read(String yaml) throws Exception {
        return new SurveyFileCodec().read("poll", YamlConfigurationLoader.builder().buildAndLoadString(yaml));
    }

    private static String refusal(String yaml) {
        return Assertions.assertThrows(SerializationException.class, () -> read(yaml)).getMessage();
    }

    @Test
    void eachRewardIsWrittenUnderTheTypeNameTheEditorShows() throws Exception {
        List<Reward> rewards = List.of(new Reward.CommandReward("give {player} apple 1"),
                new Reward.PlayerCommandReward("spawn"), new Reward.MessageReward("Thanks"),
                new Reward.TitleReward("Thanks", "for voting"), new Reward.BroadcastReward("{player} voted"));
        ConfigurationNode root = YamlConfigurationLoader.builder().build().createNode();
        new SurveyFileCodec().write(read("name: Poll\n" + QUESTION).withRewards(rewards), root);

        List<? extends ConfigurationNode> written = root.node("rewards").childrenList();
        for (int i = 0; i < rewards.size(); i++) {
            Assertions.assertEquals(List.of(SurveyFileCodec.rewardType(rewards.get(i))),
                    List.copyOf(written.get(i).childrenMap().keySet()));
        }
    }

    @Test
    void aWellFormedFileIsRead() throws Exception {
        SurveyDefinition s = read("name: Poll\nanonymous: true\n" + QUESTION);

        Assertions.assertTrue(s.anonymous());
        Assertions.assertEquals(1, s.questions().size());
    }

    @Test
    void aTypoInASurveyKeyIsRefused_ratherThanLeavingTheSurveyNotAnonymous() {
        String reason = refusal("name: Poll\nanonymus: true\n" + QUESTION);

        Assertions.assertTrue(reason.contains("anonymus"), reason);
    }

    @Test
    void anUnknownStatusOrTypeIsRefusedNamingTheChoices() {
        String status = refusal("name: Poll\nstatus: opne\n" + QUESTION);
        String type = refusal("name: Poll\n" + QUESTION.replace("type: SINGLE", "type: singel"));

        Assertions.assertTrue(status.contains("Unknown status \"opne\" (expected one of [DRAFT, OPEN, CLOSED])."), status);
        Assertions.assertTrue(type.contains("Question \"colour\" has unknown type \"singel\" (expected one of [TEXT, SINGLE, MULTIPLE, YES_NO])."), type);
    }

    @Test
    void aStatusAndTypeAreReadInAnyCase() throws Exception {
        SurveyDefinition s = read("name: Poll\nstatus: \" Open \"\n" + QUESTION.replace("type: SINGLE", "type: single"));

        Assertions.assertEquals(SurveyStatus.OPEN, s.status());
        Assertions.assertEquals(QuestionType.SINGLE, s.questions().get(0).type());
    }

    @Test
    void aTypoInAQuestionKeyIsRefused() {
        String reason = refusal(QUESTION.replace("text:", "requird: false\n    text:"));

        Assertions.assertTrue(reason.contains("requird"), reason);
    }

    @Test
    void aTypoInAnOptionKeyIsRefused() {
        String reason = refusal(QUESTION.replace("label: \"Red\"", "lable: \"Red\""));

        Assertions.assertTrue(reason.contains("lable"), reason);
    }

    @Test
    void aTypoInATitleRewardKeyIsRefused() {
        String reason = refusal("rewards:\n  - title: { title: Hi, subtitel: there }\n" + QUESTION);

        Assertions.assertTrue(reason.contains("subtitel"), reason);
    }

    @ParameterizedTest
    @ValueSource(strings = {"anonymous: tru", "featured: maybe", "requires-permission: 2"})
    void anUnreadableSurveyFlagIsRefused_ratherThanReadAsFalse(String line) {
        refusal(line + "\n" + QUESTION);
    }

    @Test
    void anUnreadableRequiredIsRefused() {
        refusal(QUESTION.replace("text:", "required: sometimes\n    text:"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"lots", "1.5", "true", "99999999999"})
    void anUnreadableSelectionLimitIsRefused(String min) {
        refusal(QUESTION.replace("type: SINGLE", "type: MULTIPLE\n    min: " + min));
    }

    @Test
    void aSelectionLimitIsRead() throws Exception {
        SurveyDefinition s = read(QUESTION.replace("type: SINGLE", "type: MULTIPLE\n    min: 1\n    max: \"2\""));

        Assertions.assertEquals(1, s.questions().get(0).min());
        Assertions.assertEquals(2, s.questions().get(0).max());
    }

    @Test
    void selectionLimitsOnAQuestionThatIsNotMultipleAreRefused_ratherThanIgnored() {
        String reason = refusal(QUESTION.replace("text:", "min: 2\n    text:"));

        Assertions.assertTrue(reason.contains("MULTIPLE"), reason);
    }

    @ParameterizedTest
    @ValueSource(strings = {"TEXT", "YES_NO"})
    void optionsOnAQuestionThatHasNoneToChooseAreRefused(String type) {
        refusal(QUESTION.replace("SINGLE", type));
    }

    @Test
    void questionsThatAreNotAListAreRefused_ratherThanReadAsNone() {
        refusal("questions: colour\n");
    }

    @Test
    void aSectionWhereTextBelongsIsRefused_ratherThanReadAsEmpty() {
        refusal(QUESTION.replace("text: \"Favourite colour?\"", "text: { a: b }"));
    }

    @Test
    void theUsualWaysOfWritingTrueAndFalseAreAccepted() throws Exception {
        Assertions.assertTrue(read("anonymous: true\n" + QUESTION).anonymous());
        Assertions.assertFalse(read("anonymous: false\n" + QUESTION).anonymous());
        Assertions.assertTrue(read("anonymous: yes\n" + QUESTION).anonymous());
    }
}
