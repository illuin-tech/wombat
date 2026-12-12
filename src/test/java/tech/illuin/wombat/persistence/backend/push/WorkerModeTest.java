package tech.illuin.wombat.persistence.backend.push;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.persistence.backend.PersistenceEngine;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@QuarkusTest
@TestProfile(WorkerModeTest.WorkerProfile.class)
class WorkerModeTest
{
    @Inject
    PersistenceEngine engine;
    @Inject
    @DataSource("sqlite")
    AgroalDataSource dataSource;

    /* The datasource's backend stays mounted for the configuration tables, but metrics go to the push one. */
    @Test
    void worker_mountsThePushBackendNextToItsDatabase()
    {
        assertTrue(this.engine.isMounted(PushBackendConfig.BACKEND_PUSH));
        assertTrue(this.engine.isMounted("sqlite"));
        assertInstanceOf(PushMetricStore.class, this.engine.stores(PushBackendConfig.BACKEND_PUSH).get(ServiceFamily.KUBERNETES_CONTAINER).orElseThrow());
    }

    @Test
    void worker_acceptsNoPushedMetrics()
    {
        given().contentType(ContentType.JSON).body("[]").when().post("/api/workers/east/metrics").then().statusCode(404);
    }

    /*
     * Each connection to an in-memory database opens one of its own: a caller arriving while the database is in use waits
     * for the pool's connection, rather than reading an empty database of its own.
     */
    @Test
    void worker_servesOneDatabaseToConcurrentCallers() throws Exception
    {
        CompletableFuture<Integer> second;
        try (Connection first = this.dataSource.getConnection())
        {
            second = CompletableFuture.supplyAsync(this::countVocabularies);
            assertThrows(TimeoutException.class, () -> second.get(500, TimeUnit.MILLISECONDS));
        }
        assertEquals(0, second.get(5, TimeUnit.SECONDS));
    }

    private int countVocabularies()
    {
        try (Connection connection = this.dataSource.getConnection(); ResultSet rows = connection.createStatement().executeQuery("SELECT count(*) FROM term_vocabularies"))
        {
            rows.next();
            return rows.getInt(1);
        }
        catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    public static class WorkerProfile implements QuarkusTestProfile
    {
        @Override
        public Map<String, String> getConfigOverrides()
        {
            return Map.of(
                "wombat.mode", "worker",
                "wombat.worker.id", "test-worker",
                "wombat.worker.aggregator.url", "http://localhost:0",
                "wombat.worker.aggregator.api-key", "unused"
            );
        }
    }
}
