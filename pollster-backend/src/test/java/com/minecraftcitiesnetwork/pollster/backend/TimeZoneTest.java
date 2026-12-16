package com.minecraftcitiesnetwork.pollster.backend;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.time.Instant;

/** Times are stored as UTC wall-clock time, whatever zone the server's JVM runs in. */
class TimeZoneTest extends AbstractDatabaseTest {

    @Test
    void aStoredTimeIsWrittenInUtc() throws SQLException {
        this.backend.open("tz", HASH, Instant.parse("2026-01-02T03:04:05Z"));

        Assertions.assertEquals("2026-01-02 03:04:05",
                string("SELECT CAST(opened_at AS CHAR) FROM pollster_survey_state WHERE survey_id = 'tz'"));
    }

    @Test
    void theConnectionIsPinnedToUtcEvenWhereTheJvmIsNot() {
        String url = PollsterDatabase.jdbcUrl(new DatabaseSettings("mariadb://db:3306/pollster", "u", "p"));

        Assertions.assertTrue(url.contains("connectionTimeZone=UTC"), url);
        Assertions.assertTrue(url.contains("forceConnectionTimeZoneToSession=true"), url);
        Assertions.assertTrue(url.contains("preserveInstants=true"), url);
    }

    @Test
    void anExistingQueryStringIsKept() {
        String url = PollsterDatabase.jdbcUrl(new DatabaseSettings("mariadb://db:3306/pollster?useSsl=true", "u", "p"));

        Assertions.assertTrue(url.startsWith("jdbc:mariadb://db:3306/pollster?useSsl=true&"), url);
    }
}
