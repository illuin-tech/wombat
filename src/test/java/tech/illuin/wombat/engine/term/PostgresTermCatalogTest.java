package tech.illuin.wombat.engine.term;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import tech.illuin.wombat.persistence.backend.postgres.PostgresProfile;

/**
 * {@link TermCatalogTest} on Postgres, whose JSON reading and ordering differ from SQLite's.
 */
@QuarkusTest
@TestProfile(PostgresProfile.class)
class PostgresTermCatalogTest extends TermCatalogTest
{
}
