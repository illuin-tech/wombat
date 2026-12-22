package tech.illuin.wombat.persistence;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tech.illuin.wombat.persistence.backend.postgres.PostgresTestContainer;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The history migration gives every asset stored before it a first row: the profile it declares, held since it was
 * created. An asset stored without a profile gets none.
 */
class AssetHistoryMigrationTest
{
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String PROFILE = "{\"type\":\"inferred\",\"location\":\"FRA\"}";

    @TempDir
    static Path tempDir;

    @Test
    void sqlite_startsTheHistoryOfStoredAssets() throws SQLException
    {
        String url = "jdbc:sqlite:" + tempDir.resolve("history.db");

        this.assertStartsTheHistory(url, null, null, "sqlite", "36", "1000", "2000");
    }

    @Test
    void postgres_startsTheHistoryOfStoredAssets() throws SQLException
    {
        String url = PostgresTestContainer.freshDatabase("wombat_asset_history");

        this.assertStartsTheHistory(url, PostgresTestContainer.username(), PostgresTestContainer.password(), "postgresql", "27", "to_timestamp(1)", "to_timestamp(2)");
    }

    private void assertStartsTheHistory(String url, String user, String password, String chain, String before, String created, String updated) throws SQLException
    {
        migrate(url, user, password, chain, before);
        try (Connection connection = DriverManager.getConnection(url, user, password); Statement statement = connection.createStatement())
        {
            statement.executeUpdate("INSERT INTO environments (id, name, created_at, updated_at) VALUES ('env', 'Env', %1$s, %1$s)".formatted(created));
            for (String[] asset : new String[][] { { "c", "{\"id\":\"c\",\"profile\":" + PROFILE + "}" }, { "u", "{\"id\":\"u\"}" } })
            {
                statement.executeUpdate("INSERT INTO assets (id, environment_id, name, type, properties, created_at, updated_at) VALUES ('%s', 'env', 'Name', 'some-type', '%s', %s, %s)"
                    .formatted(asset[0], asset[1], created, updated));
            }
        }

        migrate(url, user, password, chain, null);

        try (Connection connection = DriverManager.getConnection(url, user, password);
             Statement statement = connection.createStatement();
             ResultSet row = statement.executeQuery("SELECT asset_id, environment_id, asset_type, profile, valid_from = %s AS since_created FROM asset_profile_history".formatted(created)))
        {
            assertTrue(row.next());
            assertEquals("c", row.getString("asset_id"));
            assertEquals("env", row.getString("environment_id"));
            assertEquals("some-type", row.getString("asset_type"));
            assertEquals(JSON.readTree(PROFILE), JSON.readTree(row.getString("profile")));
            assertTrue(row.getBoolean("since_created"));
            assertFalse(row.next());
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
