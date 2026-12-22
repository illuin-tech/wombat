package tech.illuin.wombat.persistence;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.endpoint.AggregatorProfile;
import tech.illuin.wombat.endpoint.WorkerProfile;
import tech.illuin.wombat.persistence.backend.PersistenceEngine;
import tech.illuin.wombat.persistence.backend.postgres.PostgresProfile;
import tech.illuin.wombat.persistence.dialect.JsonPathDialect;

import static org.junit.jupiter.api.Assertions.*;

/** Verifies that the SQLite file backend is mounted when configured with a file-based JDBC URL. */
@QuarkusTest
@TestProfile(SQLiteFileProfile.class)
class SQLiteFileBackendVerificationTest
{
    @Inject PersistenceEngine engine;
    @Inject PersistenceBackendProperties backendProps;
    @Inject JsonPathDialect jsonPathDialect;

    @Test
    void sqlite_file_backend_is_mounted()
    {
        assertTrue(this.engine.isMounted("sqlite"), "SQLite backend should be mounted");
        assertEquals(BackendMode.sqlite, this.backendProps.mode(), "Backend mode should be sqlite");
        assertSame(JsonPathDialect.SQLITE, this.jsonPathDialect, "JsonPathDialect should be SQLITE");
    }
}

/** Verifies that the SQLite in-memory backend is mounted with jdbc:sqlite::memory:, which the tests run on by default. */
@QuarkusTest
class SQLiteInMemoryBackendVerificationTest
{
    @Inject PersistenceEngine engine;
    @Inject PersistenceBackendProperties backendProps;
    @Inject JsonPathDialect jsonPathDialect;

    @Test
    void sqlite_in_memory_backend_is_mounted()
    {
        assertTrue(this.engine.isMounted("sqlite"), "SQLite backend should be mounted");
        assertEquals(BackendMode.sqlite, this.backendProps.mode(), "Backend mode should be sqlite");
        assertSame(JsonPathDialect.SQLITE, this.jsonPathDialect, "JsonPathDialect should be SQLITE");
    }
}

/** Verifies that the PostgreSQL backend is mounted when configured with mode=postgresql. */
@QuarkusTest
@TestProfile(PostgresProfile.class)
class PostgresBackendVerificationTest
{
    @Inject PersistenceEngine engine;
    @Inject PersistenceBackendProperties backendProps;
    @Inject JsonPathDialect jsonPathDialect;

    @Test
    void postgres_backend_is_mounted()
    {
        assertTrue(this.engine.isMounted("postgresql"), "PostgreSQL backend should be mounted");
        assertEquals(BackendMode.postgresql, this.backendProps.mode(), "Backend mode should be postgresql");
        assertSame(JsonPathDialect.POSTGRESQL, this.jsonPathDialect, "JsonPathDialect should be POSTGRESQL");
    }
}

/** Verifies that aggregator mode keeps the configured backend (not overridden). */
@QuarkusTest
@TestProfile(AggregatorProfile.class)
class AggregatorBackendVerificationTest
{
    @Inject PersistenceEngine engine;
    @Inject PersistenceBackendProperties backendProps;
    @Inject JsonPathDialect jsonPathDialect;

    @Test
    void aggregator_keeps_configured_backend()
    {
        assertTrue(this.engine.isMounted("sqlite"), "Aggregator should mount sqlite backend");
        assertEquals(BackendMode.sqlite, this.backendProps.mode(), "Aggregator mode should keep sqlite");
        assertSame(JsonPathDialect.SQLITE, this.jsonPathDialect, "Aggregator should use SQLITE dialect");
    }
}

/** Verifies that worker mode forces sqlite in-memory via NodeModeConfigSourceFactory. */
@QuarkusTest
@TestProfile(WorkerProfile.class)
class WorkerBackendVerificationTest
{
    @Inject PersistenceEngine engine;
    @Inject PersistenceBackendProperties backendProps;
    @Inject JsonPathDialect jsonPathDialect;

    @Test
    void worker_forces_sqlite_in_memory_override()
    {
        assertTrue(this.engine.isMounted("sqlite"), "Worker should mount sqlite backend (override)");
        assertEquals(BackendMode.sqlite, this.backendProps.mode(), "Worker mode should override to sqlite");
        assertSame(JsonPathDialect.SQLITE, this.jsonPathDialect, "Worker should use SQLITE dialect");
    }
}
