package com.minecraftcitiesnetwork.pollster.backend;

import com.minecraftcitiesnetwork.pollster.backend.mapper.SurveyStateMapper;
import org.apache.ibatis.session.SqlSession;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * A mapper call must be one round trip. MyBatis asks the driver for the type of every parameter that
 * declares no {@code jdbcType}, and MariaDB Connector/J can only answer after preparing the statement
 * on the server.
 */
class ParameterMetadataTest extends AbstractDatabaseTest {

    @Test
    void aMapperCallDoesNotPrepareItsStatementOnTheServer() throws SQLException {
        try (SqlSession session = database.openSession()) {
            SurveyStateMapper mapper = session.getMapper(SurveyStateMapper.class);
            Connection connection = session.getConnection();
            int before = prepares(connection);

            mapper.insert("survey", HASH, NOW);
            mapper.select("survey");
            mapper.close("survey", NOW);

            Assertions.assertEquals(before, prepares(connection));
        }
    }

    /** How many statements this connection has asked the server to prepare. */
    private static int prepares(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet status = statement.executeQuery("SHOW SESSION STATUS LIKE 'Com_stmt_prepare'")) {
            Assertions.assertTrue(status.next());
            return status.getInt("Value");
        }
    }
}
