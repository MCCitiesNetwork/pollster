package com.minecraftcitiesnetwork.pollster.ui.admin;

import com.minecraftcitiesnetwork.pollster.SurveyInvalidException;
import com.minecraftcitiesnetwork.pollster.api.validation.ValidationProblem;
import com.minecraftcitiesnetwork.pollster.api.validation.ValidationProblem.Code;
import com.minecraftcitiesnetwork.pollster.config.MessageKeys;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Validation problems reach admins in the server's configured wording, never as the validator's English. */
class ProblemMessagesTest {

    @TempDir
    Path dir;

    @Test
    void everyCodeHasAShippedMessageWithItsValuesFilledIn() {
        AdminFixture f = new AdminFixture(this.dir);
        for (Code code : Code.values()) {
            Map<String, String> values = new HashMap<>();
            code.placeholders().forEach(name -> values.put(name, "VALUE"));
            String key = MessageKeys.problem(code);
            String line = AdminSupport.problemLine(f.ui, new ValidationProblem(null, code, values));

            Assertions.assertNotEquals(key, line, "messages.yml has no " + key);
            Assertions.assertFalse(line.contains("<"), code + " left a placeholder: " + line);
            Assertions.assertEquals(code.placeholders().isEmpty(), !line.contains("VALUE"), code + ": " + line);
        }
    }

    @Test
    void anOperatorsWordingIsWhatTheAdminSees() {
        AdminFixture f = new AdminFixture(this.dir);
        f.messages.setMessage(MessageKeys.problem(Code.OPTION_KEY_DUPLICATE), "Clé en double : <option>");
        SurveyInvalidException invalid = new SurveyInvalidException(List.of(
                new ValidationProblem(null, Code.OPTION_KEY_DUPLICATE, Map.of("option", "rouge"))));

        Assertions.assertEquals("Clé en double : rouge", AdminFixture.plain(AdminSupport.reason(f.ui, invalid)));
    }
}
