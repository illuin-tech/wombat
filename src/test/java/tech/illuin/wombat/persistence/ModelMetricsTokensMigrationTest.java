package tech.illuin.wombat.persistence;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.source.data.LLMData;
import tech.illuin.wombat.persistence.backend.postgres.PostgresTestContainer;
import tech.illuin.wombat.persistence.model.LLMDataConverter;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;

/**
 * The token migration rewrites the rows stored before it: their output tokens move under data's tokens, and the kinds
 * they never measured stay null.
 */
class ModelMetricsTokensMigrationTest
{
    /* A row as collection stored it before the migration */
    private static final String STORED_ROW = """
        INSERT INTO model_metrics (instant_ms, asset_id, environment_id, asset_type, data, output_tokens, request_count, compacted)
        VALUES (0, 'chat-asset', 'env', 'tech.illuin.wombat-module.llm-prometheus',
                '{"family":"LLM","serviceId":"chat","provider":"mistralai","model":"mistral-large-latest","location":"FRA","outputTokens":500,"requests":3}',
                500, 3, 1)
        """;

    @TempDir
    static Path tempDir;

    @Test
    void sqlite_movesTheStoredOutputTokensUnderTokens() throws SQLException
    {
        String url = "jdbc:sqlite:" + tempDir.resolve("tokens.db");

        this.assertMigratesTheStoredRow(url, null, null, "sqlite", "30");
    }

    @Test
    void postgres_movesTheStoredOutputTokensUnderTokens() throws SQLException
    {
        String url = PostgresTestContainer.freshDatabase("wombat_tokens");

        this.assertMigratesTheStoredRow(url, PostgresTestContainer.username(), PostgresTestContainer.password(), "postgresql", "21");
    }

    private void assertMigratesTheStoredRow(String url, String user, String password, String chain, String before) throws SQLException
    {
        migrate(url, user, password, chain, before);
        try (Connection connection = DriverManager.getConnection(url, user, password); Statement statement = connection.createStatement())
        {
            statement.executeUpdate(STORED_ROW);
        }

        migrate(url, user, password, chain, null);

        try (Connection connection = DriverManager.getConnection(url, user, password);
             Statement statement = connection.createStatement();
             ResultSet row = statement.executeQuery("SELECT data, output_tokens, input_tokens, cached_input_tokens FROM model_metrics"))
        {
            assertTrue(row.next());
            assertEquals(
                new LLMData("chat", ModelProviderId.of("mistralai"), ModelId.of("mistral-large-latest"), FRANCE, TokenUsage.of(OUTPUT, 500), 3, Money.NONE),
                new LLMDataConverter().convertToEntityAttribute(row.getString("data"))
            );
            assertEquals(500L, row.getLong("output_tokens"));
            assertNull(row.getObject("input_tokens"));
            assertNull(row.getObject("cached_input_tokens"));
        }
    }

    /* Up to the target version, or every migration when it is null */
    private static void migrate(String url, String user, String password, String chain, String target)
    {
        var configuration = Flyway.configure()
            .dataSource(url, user, password)
            .locations("classpath:db/migration/" + chain);
        if (target != null)
            configuration.target(target);
        configuration.load().migrate();
    }
}
