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
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The settings-block migration rewrites the assets stored before it, those of simulations, and the audit's snapshots:
 * every key but the identity's and the profile moves under {@code settings}, the kebab-case environment id and the name
 * aside.
 */
class AssetSettingsBlockMigrationTest
{
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String CLUSTER_TYPE = "tech.illuin.wombat-module.kubernetes-api";
    private static final String STATIC_TYPE = "tech.illuin.wombat-module.llm-static";

    /* A cluster as stored before the migration, with the legacy kebab-case environment id and a name */
    private static final String FLAT_CLUSTER = """
        {"id":"c","environment-id":"env","type":"%s","name":"Cluster","namespaces":["ns"],"auth":{"type":"kubeconfig","key":"k"},\
        "profile":{"type":"inferred","location":"FRA"}}""".formatted(CLUSTER_TYPE);
    private static final String NESTED_CLUSTER = """
        {"id":"c","environmentId":"env","type":"%s","profile":{"type":"inferred","location":"FRA"},\
        "settings":{"namespaces":["ns"],"auth":{"type":"kubeconfig","key":"k"}}}""".formatted(CLUSTER_TYPE);
    /* An asset-type of no settings */
    private static final String STATIC = """
        {"id":"s","environmentId":"env","type":"%s","profile":{"zoneId":"Europe/Paris"}}""".formatted(STATIC_TYPE);
    /* Already nested: left as is */
    private static final String NESTED = """
        {"id":"n","environmentId":"env","type":"%s","profile":{"type":"inferred"},"settings":{"namespaces":[]}}""".formatted(CLUSTER_TYPE);

    @TempDir
    static Path tempDir;

    @Test
    void sqlite_movesTheSettingsOfAssetsAndSnapshotsUnderSettings() throws Exception
    {
        String url = "jdbc:sqlite:" + tempDir.resolve("settings-block.db");

        this.assertMigrates(url, null, null, "sqlite", "37", "0");
    }

    @Test
    void postgres_movesTheSettingsOfAssetsAndSnapshotsUnderSettings() throws Exception
    {
        String url = PostgresTestContainer.freshDatabase("wombat_settings_block");

        this.assertMigrates(url, PostgresTestContainer.username(), PostgresTestContainer.password(), "postgresql", "28", "now()");
    }

    private void assertMigrates(String url, String user, String password, String chain, String before, String now) throws Exception
    {
        migrate(url, user, password, chain, before);
        try (Connection connection = DriverManager.getConnection(url, user, password); Statement statement = connection.createStatement())
        {
            statement.executeUpdate("INSERT INTO environments (id, name, created_at, updated_at) VALUES ('env', 'Env', %1$s, %1$s)".formatted(now));
            for (String[] asset : new String[][] { { "c", CLUSTER_TYPE, FLAT_CLUSTER }, { "s", STATIC_TYPE, STATIC }, { "n", CLUSTER_TYPE, NESTED } })
            {
                statement.executeUpdate("INSERT INTO assets (id, environment_id, name, type, properties, created_at, updated_at) VALUES ('%s', 'env', 'Name', '%s', '%s', %4$s, %4$s)"
                    .formatted(asset[0], asset[1], asset[2], now));
            }
            statement.executeUpdate("INSERT INTO simulations (id, name, created_at, updated_at) VALUES ('sim', 'Sim', %1$s, %1$s)".formatted(now));
            statement.executeUpdate("INSERT INTO simulation_assets (simulation_id, id, name, type, properties, created_at, updated_at) VALUES ('sim', 'c', 'Name', '%s', '%s', %3$s, %3$s)".formatted(CLUSTER_TYPE, FLAT_CLUSTER, now));
            statement.executeUpdate("INSERT INTO asset_config_history (asset_id, environment_id, action, changed_at, snapshot) VALUES ('c', 'env', 'CREATE', %s, '%s')"
                .formatted(now, "{\"id\":\"c\",\"name\":\"Cluster\",\"type\":\"" + CLUSTER_TYPE + "\",\"data\":" + FLAT_CLUSTER + "}"));
        }

        migrate(url, user, password, chain, null);

        try (Connection connection = DriverManager.getConnection(url, user, password); Statement statement = connection.createStatement())
        {
            Map<String, String> assets = new HashMap<>();
            try (ResultSet rows = statement.executeQuery("SELECT id, properties FROM assets"))
            {
                while (rows.next())
                    assets.put(rows.getString("id"), rows.getString("properties"));
            }
            assertEquals(JSON.readTree(NESTED_CLUSTER), JSON.readTree(assets.get("c")));
            assertEquals(JSON.readTree(STATIC), JSON.readTree(assets.get("s")));
            assertEquals(JSON.readTree(NESTED), JSON.readTree(assets.get("n")));

            try (ResultSet row = statement.executeQuery("SELECT properties FROM simulation_assets"))
            {
                row.next();
                assertEquals(JSON.readTree(NESTED_CLUSTER), JSON.readTree(row.getString("properties")));
            }

            try (ResultSet row = statement.executeQuery("SELECT snapshot FROM asset_config_history"))
            {
                row.next();
                assertEquals(
                    JSON.readTree("{\"id\":\"c\",\"name\":\"Cluster\",\"type\":\"" + CLUSTER_TYPE + "\",\"data\":" + NESTED_CLUSTER + "}"),
                    JSON.readTree(row.getString("snapshot"))
                );
            }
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
