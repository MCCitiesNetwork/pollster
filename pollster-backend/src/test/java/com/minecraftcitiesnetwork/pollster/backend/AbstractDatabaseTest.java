package com.minecraftcitiesnetwork.pollster.backend;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.testcontainers.mariadb.MariaDBContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

abstract class AbstractDatabaseTest {

    protected static final String ROOT_PASSWORD = "rootpass";
    private static final String VERSION_TABLE = "pollster_schema_version";

    // One container and one pool for every test class; both are torn down with the JVM.
    protected static final MariaDBContainer CONTAINER = new MariaDBContainer("mariadb:11.7")
            .withEnv("MARIADB_ROOT_PASSWORD", ROOT_PASSWORD);

    static {
        CONTAINER.start();
    }

    protected static final String HASH = "a".repeat(64);
    protected static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.SECONDS);

    protected static PollsterDatabase database;

    protected MariaPollsterBackend backend;

    /** The settings for the shared container, as the plugin would be configured. */
    protected static DatabaseSettings settings() {
        // PollsterDatabase prepends "jdbc:" itself.
        String url = CONTAINER.getJdbcUrl().substring("jdbc:".length());
        return new DatabaseSettings(url, CONTAINER.getUsername(), CONTAINER.getPassword());
    }

    @BeforeAll
    static void openDatabase() throws SQLException {
        if (database == null) {
            database = PollsterDatabase.open(settings(), Logger.getLogger("test"));
        }
    }

    @BeforeEach
    void truncateTables() throws SQLException {
        try (Connection connection = DriverManager.getConnection(CONTAINER.getJdbcUrl(), "root", ROOT_PASSWORD);
             Statement statement = connection.createStatement()) {
            List<String> tables = new ArrayList<>();
            try (ResultSet rs = statement.executeQuery(
                    "SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE()"
                            + " AND table_name LIKE 'pollster\\_%'")) {
                while (rs.next()) {
                    String name = rs.getString(1);
                    if (!name.equals(VERSION_TABLE)) {
                        tables.add(name);
                    }
                }
            }
            statement.execute("SET FOREIGN_KEY_CHECKS = 0");
            for (String table : tables) {
                statement.execute("TRUNCATE TABLE `" + table + "`");
            }
            statement.execute("SET FOREIGN_KEY_CHECKS = 1");
        }
    }

    @BeforeEach
    void createBackend() {
        this.backend = new MariaPollsterBackend(database);
    }

    /** A submission for {@link #HASH} that started 30 seconds before {@link #NOW}. */
    protected static ResponseSubmission submission(String surveyId, UUID player, List<AnswerRowInput> answers) {
        return new ResponseSubmission(surveyId, HASH, player, NOW.minusSeconds(30), NOW, answers);
    }

    /** The first column of the first row of {@code sql}, as an int. */
    protected static int count(String sql) throws SQLException {
        return queryScalar(sql, rs -> rs.getInt(1));
    }

    /** The first column of the first row of {@code sql}, as a string. */
    protected static String string(String sql) throws SQLException {
        return queryScalar(sql, rs -> rs.getString(1));
    }

    private static <T> T queryScalar(String sql, ColumnReader<T> read) throws SQLException {
        try (Connection connection = database.dataSource().getConnection();
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(sql)) {
            rs.next();
            return read.read(rs);
        }
    }

    @FunctionalInterface
    private interface ColumnReader<T> {
        T read(ResultSet rs) throws SQLException;
    }
}
