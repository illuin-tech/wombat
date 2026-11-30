package tech.illuin.wombat.endpoint;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import jakarta.inject.Inject;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.context.WombatContextProvider;
import tech.illuin.wombat.engine.context.WorkerEnvironmentService;
import tech.illuin.wombat.engine.monitor.MonitoredEnvironments;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A worker whose environments are also managed through {@code api/environments} and {@code api/assets}, e.g. by a
 * sidecar listing the namespaces of its cluster, on top of those of its file ({@code monitored-environments-test.yaml}:
 * assets {@code test-cluster} and {@code test-llm} in environment {@code test}). The application is shared by the tests,
 * hence their order.
 */
@QuarkusTest
@TestProfile(WorkerEnvironmentsApiTest.ApiManagedWorkerProfile.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class WorkerEnvironmentsApiTest
{
    @Inject
    WorkerEnvironmentService service;

    @Inject
    WombatContextProvider context;

    /* After a restart, declaring only the file would delete the assets created through the API on the aggregator. */
    @Test
    @Order(1)
    void nothingIsDeclared_untilSomethingIsCreatedThroughTheApi()
    {
        assertEquals(Optional.empty(), this.service.current());
    }

    @Test
    @Order(2)
    void createdAssets_areSampledAndDeclared_withTheFileOnes()
    {
        this.createEnvironment("ns-a").statusCode(201);
        this.createAsset("ns-a", "ns-a-cluster", "test-kubeconfig").statusCode(201);

        assertTrue(this.sampledAssetIds().containsAll(Set.of("ns-a-cluster", "test-cluster")));
        MonitoredEnvironments declared = this.service.current().orElseThrow();
        assertEquals(Set.of("test", "ns-a"), declared.environments().keySet());
        assertEquals(List.of("ns-a-cluster"), declared.environments().get("ns-a").assets().stream().map(asset -> asset.identity().id()).toList());
    }

    @Test
    @Order(3)
    void deletedAssets_areNoLongerDeclared()
    {
        this.createEnvironment("ns-b").statusCode(201);
        this.createAsset("ns-b", "ns-b-cluster", "test-kubeconfig").statusCode(201);
        given().when().delete("/api/assets/ns-b-cluster").then().statusCode(204);
        given().when().delete("/api/environments/ns-b").then().statusCode(204);

        assertFalse(this.sampledAssetIds().contains("ns-b-cluster"));
        assertFalse(this.service.current().orElseThrow().environments().containsKey("ns-b"));
    }

    /* The file's environments can hold assets created through the API, but its assets stay read-only. */
    @Test
    @Order(4)
    void fileEnvironment_takesAssets_butItsAssetsAreReadOnly()
    {
        this.createAsset("test", "test-api-cluster", "test-kubeconfig").statusCode(201);
        given().when().delete("/api/assets/test-cluster").then().statusCode(409);

        assertEquals(
            Set.of("test-cluster", "test-llm", "test-api-cluster"),
            this.service.current().orElseThrow().environments().get("test").assets().stream().map(asset -> asset.identity().id()).collect(Collectors.toSet())
        );
    }

    /* Only the environments and assets API is opened: the worker still serves no other. */
    @Test
    @Order(5)
    void otherApis_areStillNotServed()
    {
        given().when().get("/api/modules").then().statusCode(404);
        given().contentType(ContentType.JSON).body("[]").when().post("/api/workers/east/metrics").then().statusCode(404);
    }

    private ValidatableResponse createEnvironment(String id)
    {
        return given().contentType(ContentType.JSON).body("""
            {"id": "%1$s", "name": "%1$s"}""".formatted(id)).when().post("/api/environments").then();
    }

    /** One Kubernetes asset limited to the namespace. Asset properties are camelCase in JSON, as everywhere in the API. */
    private ValidatableResponse createAsset(String namespace, String id, String kubeconfigKey)
    {
        return this.asset("""
            {
              "id": "%2$s",
              "environmentId": "%1$s",
              "name": "%2$s",
              "type": "tech.illuin.wombat-module.kubernetes-api",
              "properties": {
                "auth": {"type": "kubeconfig", "key": "%3$s"},
                "namespaces": ["%1$s"],
                "profile": {"provider": "aws", "instanceType": "c5.large", "location": "FRA", "lifespan": 43800}
              }
            }""".formatted(namespace, id, kubeconfigKey));
    }

    private ValidatableResponse asset(String body)
    {
        return given().contentType(ContentType.JSON).body(body).when().post("/api/assets").then();
    }

    private Set<String> sampledAssetIds()
    {
        return this.context.provide().assets().stream()
            .map(Asset::identity)
            .map(AssetIdentity::id)
            .collect(Collectors.toSet());
    }

    public static class ApiManagedWorkerProfile implements QuarkusTestProfile
    {
        @Override
        public Map<String, String> getConfigOverrides()
        {
            return Map.of(
                "wombat.mode", "worker",
                "wombat.worker.id", "test-worker",
                "wombat.worker.aggregator.url", "http://localhost:0",
                "wombat.worker.aggregator.api-key", "unused",
                "wombat.worker.environments.api", "true"
            );
        }
    }
}
