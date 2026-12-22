package tech.illuin.wombat.engine.term.reconciliation;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import tech.illuin.wombat.persistence.backend.postgres.PostgresProfile;

/**
 * {@link TermReconciliationTest} on Postgres, whose time and lock handling differ from SQLite's.
 */
@QuarkusTest
@TestProfile(PostgresProfile.class)
class PostgresTermReconciliationTest extends TermReconciliationTest
{
}
