package tech.illuin.wombat.engine.term.reconciliation;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import tech.illuin.wombat.persistence.backend.postgres.PostgresTestContainer;

import java.sql.SQLException;
import java.util.Map;

/**
 * {@link TermReconciliationTest} on Postgres, whose time and lock handling differ from SQLite's.
 */
@QuarkusTest
@TestProfile(PostgresTermReconciliationTest.Profile.class)
class PostgresTermReconciliationTest extends TermReconciliationTest
{
    public static class Profile implements QuarkusTestProfile
    {
        @Override
        public Map<String, String> getConfigOverrides()
        {
            String jdbcUrl;
            try {
                jdbcUrl = PostgresTestContainer.freshDatabase("wombat_term_reconciliation_test");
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
}
