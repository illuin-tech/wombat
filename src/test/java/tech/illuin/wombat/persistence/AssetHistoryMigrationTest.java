package tech.illuin.wombat.persistence;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tech.illuin.wombat.persistence.backend.postgres.PostgresTestContainer;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The migrations creating {@code asset_profile_history} backfill it from the snapshots of {@code asset_config_history},
 * take the profile out of {@code assets.properties}, then drop the snapshots: both chains are replayed up to the previous
 * version, given the same history, then migrated.
 */
class AssetHistoryMigrationTest
{
    private static final String TYPE = "acme.test";
    private static final String SMALL = "{\"size\":\"small\"}";
    private static final String LARGE = "{\"size\":\"large\"}";

    @TempDir
    Path tempDir;

    @Test
    void sqlite_backfillsAPeriodPerChangeOfProfile() throws SQLException
    {
        String url = "jdbc:sqlite:" + this.tempDir.resolve("backfill.db");
        flyway(url, null, null, "sqlite", "31").migrate();
        try (Connection connection = DriverManager.getConnection(url))
        {
            this.givenHistory(new Dialect(connection, false));
        }
        flyway(url, null, null, "sqlite", null).migrate();

        try (Connection connection = DriverManager.getConnection(url))
        {
            assertMigrated(new Dialect(connection, false));
        }
    }

    @Test
    void postgresql_backfillsAPeriodPerChangeOfProfile() throws SQLException
    {
        String url = PostgresTestContainer.freshDatabase("wombat_profile_backfill");
        flyway(url, PostgresTestContainer.username(), PostgresTestContainer.password(), "postgresql", "22").migrate();
        try (Connection connection = PostgresTestContainer.connect(url))
        {
            this.givenHistory(new Dialect(connection, true));
        }
        flyway(url, PostgresTestContainer.username(), PostgresTestContainer.password(), "postgresql", null).migrate();

        try (Connection connection = PostgresTestContainer.connect(url))
        {
            assertMigrated(new Dialect(connection, true));
        }
    }

    /**
     * <ul>
     *     <li>{@code renamed}: created small, renamed (no new period), made large, deleted, then created again large</li>
     *     <li>{@code changed-twice}: two changes at the same instant, the last one stands</li>
     *     <li>{@code unrecorded}: an asset with no recorded change, since its creation</li>
     * </ul>
     */
    private void givenHistory(Dialect db) throws SQLException
    {
        db.execute("INSERT INTO environments (id, name, created_at, updated_at) VALUES (?, ?, ?, ?)", "e1", "Env", db.at(0), db.at(0));
        db.execute(
            "INSERT INTO assets (id, uuid, environment_id, name, type, properties, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            "unrecorded", "u1", "e1", "unrecorded", TYPE, "{\"type\":\"" + TYPE + "\",\"profile\":" + SMALL + "}", db.at(500), db.at(500)
        );
        this.change(db, "renamed", "CREATE", 1_000, SMALL);
        this.change(db, "renamed", "UPDATE", 2_000, SMALL);
        this.change(db, "renamed", "UPDATE", 3_000, LARGE);
        this.change(db, "renamed", "DELETE", 4_000, LARGE);
        this.change(db, "renamed", "CREATE", 5_000, LARGE);
        this.change(db, "changed-twice", "CREATE", 1_000, SMALL);
        this.change(db, "changed-twice", "UPDATE", 1_000, LARGE);
    }

    private void change(Dialect db, String asset, String action, long at, String profile) throws SQLException
    {
        String snapshot = "{\"id\":\"" + asset + "\",\"name\":\"" + asset + "\",\"type\":\"" + TYPE + "\",\"data\":{\"type\":\"" + TYPE + "\",\"profile\":" + profile + "}}";
        db.execute(
            "INSERT INTO asset_config_history (asset_id, environment_id, action, changed_at, snapshot) VALUES (?, ?, ?, ?, ?)",
            asset, "e1", action, db.at(at), snapshot
        );
    }

    private static void assertMigrated(Dialect db) throws SQLException
    {
        assertEquals(expectedPeriods(), periods(db));
        try (PreparedStatement statement = db.connection().prepareStatement("SELECT properties FROM assets"); ResultSet rows = statement.executeQuery())
        {
            while (rows.next())
                assertFalse(rows.getString("properties").contains("profile"), rows.getString("properties"));
        }
        assertThrows(SQLException.class, () -> {
            try (PreparedStatement statement = db.connection().prepareStatement("SELECT 1 FROM asset_config_history"))
            {
                statement.executeQuery().close();
            }
        });
    }

    private static List<String> expectedPeriods()
    {
        return List.of(
            "changed-twice large 1000-",
            "renamed small 1000-3000",
            "renamed large 3000-4000",
            "renamed large 5000-",
            "unrecorded small 500-"
        );
    }

    private static List<String> periods(Dialect db) throws SQLException
    {
        List<String> periods = new ArrayList<>();
        try (PreparedStatement statement = db.connection().prepareStatement(
            "SELECT asset_id, asset_type, profile, valid_from, valid_to FROM asset_profile_history ORDER BY asset_id, valid_from"
        ); ResultSet rows = statement.executeQuery())
        {
            while (rows.next())
            {
                assertEquals(TYPE, rows.getString("asset_type"));
                String size = rows.getString("profile").contains("small") ? "small" : "large";
                Long to = db.millis(rows, "valid_to");
                periods.add(rows.getString("asset_id") + " " + size + " " + db.millis(rows, "valid_from") + "-" + (to == null ? "" : to));
            }
        }
        return periods;
    }

    private static Flyway flyway(String url, String user, String password, String dialect, String target)
    {
        var configuration = Flyway.configure()
            .dataSource(url, user, password)
            .locations("classpath:db/migration/" + dialect);
        if (target != null)
            configuration.target(target);
        return configuration.load();
    }

    /* SQLite stores instants as epoch millis, Postgres as timestamps */
    private record Dialect(Connection connection, boolean timestamps)
    {
        Object at(long millis)
        {
            return this.timestamps ? Timestamp.from(Instant.ofEpochMilli(millis)) : millis;
        }

        Long millis(ResultSet rows, String column) throws SQLException
        {
            if (this.timestamps)
            {
                Timestamp timestamp = rows.getTimestamp(column);
                return timestamp == null ? null : timestamp.toInstant().toEpochMilli();
            }
            long value = rows.getLong(column);
            return rows.wasNull() ? null : value;
        }

        void execute(String sql, Object... parameters) throws SQLException
        {
            try (PreparedStatement statement = this.connection.prepareStatement(sql))
            {
                for (int i = 0; i < parameters.length; i++)
                    statement.setObject(i + 1, parameters[i]);
                statement.executeUpdate();
            }
        }
    }
}
