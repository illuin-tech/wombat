package tech.illuin.wombat.persistence.backend.postgres;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.sql.SQLException;
import java.util.Map;

/**
 * The PostgreSQL backend, on a database of its own.
 */
public class PostgresProfile implements QuarkusTestProfile
{
    @Override
    public Map<String, String> getConfigOverrides()
    {
        String jdbcUrl;
        try {
            jdbcUrl = PostgresTestContainer.freshDatabase("wombat_postgres_profile");
        }
        catch (SQLException e) {
            throw new IllegalStateException("Could not create PostgreSQL test database", e);
        }
        return Map.ofEntries(
            Map.entry("persistence.backend.mode", "postgresql"),
            Map.entry("persistence.backend.postgresql.jdbc-url", jdbcUrl),
            Map.entry("persistence.backend.postgresql.username", PostgresTestContainer.username()),
            Map.entry("persistence.backend.postgresql.password", PostgresTestContainer.password()),
            Map.entry("quarkus.datasource.db-kind", "postgresql"),
            Map.entry("quarkus.datasource.username", PostgresTestContainer.username()),
            Map.entry("quarkus.datasource.password", PostgresTestContainer.password()),
            Map.entry("quarkus.datasource.jdbc.url", jdbcUrl),
            Map.entry("quarkus.flyway.locations", "classpath:db/migration/postgresql"),
            Map.entry("quarkus.flyway.migrate-at-start", "true"),
            Map.entry("quarkus.flyway.clean-at-start", "true"),
            Map.entry("quarkus.flyway.clean-disabled", "false")
        );
    }
}
