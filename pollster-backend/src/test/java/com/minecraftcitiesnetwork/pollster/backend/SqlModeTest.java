package com.minecraftcitiesnetwork.pollster.backend;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.logging.Logger;

/**
 * Pollster relies on a value too long for its column failing, not being cut short (survey ids,
 * question keys). A server can turn strict mode off globally; MariaDB Connector/J adds
 * {@code STRICT_TRANS_TABLES} to every session it opens, so Pollster does not pin it itself. This
 * guards that against a driver change.
 */
class SqlModeTest extends AbstractDatabaseTest {

    @Test
    void aValueTooLongForItsColumnFailsEvenWhenTheServerIsNotStrict() throws SQLException {
        String previous = globalSqlMode(null);
        try {
            globalSqlMode("");
            try (PollsterDatabase lax = PollsterDatabase.open(settings(), Logger.getLogger("test"))) {
                MariaPollsterBackend backend = new MariaPollsterBackend(lax);

                Assertions.assertThrows(RuntimeException.class, () -> backend.open("x".repeat(60), HASH, NOW));
            }
        } finally {
            globalSqlMode(previous);
        }
        Assertions.assertEquals(0, count("SELECT COUNT(*) FROM pollster_survey_state"));
    }

    /** Sets the global mode as root when {@code mode} is non-null, and returns the mode before. */
    private static String globalSqlMode(String mode) throws SQLException {
        try (Connection connection = DriverManager.getConnection(CONTAINER.getJdbcUrl(), "root", ROOT_PASSWORD);
             Statement statement = connection.createStatement()) {
            String before;
            try (ResultSet rs = statement.executeQuery("SELECT @@GLOBAL.sql_mode")) {
                rs.next();
                before = rs.getString(1);
            }
            if (mode != null) {
                statement.execute("SET GLOBAL sql_mode = '" + mode + "'");
            }
            return before;
        }
    }
}
