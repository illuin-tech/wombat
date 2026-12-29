package tech.illuin.wombat.endpoint;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.asset.profile.RecordedOrigin;
import tech.illuin.wombat.core.asset.profile.ResolvedProfile;
import tech.illuin.wombat.core.asset.profile.kubernetes.BareServerProfile.CPU;
import tech.illuin.wombat.core.asset.profile.kubernetes.BareServerProfile.RAM;
import tech.illuin.wombat.core.context.VersionHistory;
import tech.illuin.wombat.core.context.WombatContextProvider;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIBareServerProfile;
import tech.illuin.wombat.module.kubernetes_api.profile.KubernetesProfileOrigin;
import tech.illuin.wombat.persistence.backend.api.PersistenceBackend;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;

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
    WombatContextProvider context;
    @Inject
    VersionHistory history;
    @Inject @Any
    Instance<PersistenceBackend> backends;
    @Inject
    ObjectMapper mapper;

    @Test
    @Order(1)
    void createdAssets_areSampledAndDeclared_withTheFileOnes()
    {
        assertEquals(Set.of("test-cluster", "test-llm"), this.declaredAssetIds());

        this.createEnvironment("ns-a").statusCode(201);
        this.createAsset("ns-a", "ns-a-cluster", "test-kubeconfig").statusCode(201);

        assertTrue(this.sampledAssetIds().containsAll(Set.of("ns-a-cluster", "test-cluster")));
        assertEquals(Set.of("ns-a-cluster"), this.sampledAssetIds("ns-a"));
        assertEquals(Set.of("test-cluster", "test-llm", "ns-a-cluster"), this.declaredAssetIds());
    }

    @Test
    @Order(2)
    void deletedAssets_areNoLongerDeclared()
    {
        this.createEnvironment("ns-b").statusCode(201);
        this.createAsset("ns-b", "ns-b-cluster", "test-kubeconfig").statusCode(201);
        assertTrue(this.declaredAssetIds().contains("ns-b-cluster"));
        given().when().delete("/api/assets/ns-b-cluster").then().statusCode(204);
        given().when().delete("/api/environments/ns-b").then().statusCode(204);

        assertFalse(this.sampledAssetIds().contains("ns-b-cluster"));
        assertFalse(this.declaredAssetIds().contains("ns-b-cluster"));
        assertTrue(this.context.provide().environments().stream().noneMatch(environment -> environment.id().equals("ns-b")));
    }

    /* The file's environments can hold assets created through the API, but its assets stay read-only. */
    @Test
    @Order(3)
    void fileEnvironment_takesAssets_butItsAssetsAreReadOnly()
    {
        this.createAsset("test", "test-api-cluster", "test-kubeconfig").statusCode(201);
        given().when().delete("/api/assets/test-cluster").then().statusCode(409);

        assertEquals(Set.of("test-cluster", "test-llm", "test-api-cluster"), this.sampledAssetIds("test"));
    }

    /* Only the environments, assets and workspaces API is opened: the worker still serves no other. */
    @Test
    @Order(4)
    void otherApis_areStillNotServed()
    {
        given().when().get("/api/modules").then().statusCode(404);
        given().contentType(ContentType.JSON).body("[]").when().post("/api/workers/east/metrics").then().statusCode(404);
    }

    /* The monitor infers it when it samples the asset, which can be after the first declaration. */
    @Test
    @Order(5)
    void inferredProfile_isDeclaredOnceInferred()
    {
        this.asset("""
            {
              "id": "inferred-cluster",
              "environmentId": "test",
              "name": "inferred-cluster",
              "type": "tech.illuin.wombat-module.kubernetes-api",
              "properties": {
                "settings": {"auth": {"type": "kubeconfig", "key": "test-kubeconfig"}, "namespaces": ["test-ns"]},
                "profile": {"type": "inferred"}
              }
            }""").statusCode(201);
        assertEquals(0, this.declared().get("profiles").size());

        Asset asset = this.context.provide().assets().stream()
            .filter(candidate -> candidate.identity().id().equals("inferred-cluster"))
            .findFirst().orElseThrow();
        Profile profile = new KubernetesAPIBareServerProfile(FRANCE, Lifetime.ofYears(5), new CPU(1, 4, 2, null), new RAM(1, 32), null, null, null, 3);
        this.history.submit(asset, new ResolvedProfile(profile, RecordedOrigin.of(KubernetesProfileOrigin.NODES), List.of()), Instant.now());

        assertEquals(List.of("inferred-cluster"), this.declared().get("profiles").valueStream().map(sample -> sample.get("asset").get("id").asString()).toList());
    }

    /*
     * What manages the environments puts them in workspaces it names, e.g. one per customer, and moves them as they
     * change: the declaration tells the workspace of each environment, and the name of those it uses.
     */
    @Test
    @Order(6)
    void environments_areDeclaredInTheirWorkspace_withItsName()
    {
        given().contentType(ContentType.JSON).body("""
            {"id": "team-a", "name": "acme", "description": "Team A's environments"}""").when().post("/api/workspaces").then().statusCode(201);
        given().contentType(ContentType.JSON).body("""
            {"id": "ns-c", "name": "ns-c"}""").queryParam("workspace", "team-a").when().post("/api/environments").then().statusCode(201);
        given().contentType(ContentType.JSON).queryParam("workspace", "team-a").body("""
            {
              "id": "ns-c-cluster",
              "environmentId": "ns-c",
              "name": "ns-c",
              "type": "tech.illuin.wombat-module.kubernetes-api",
              "properties": {
                "settings": {"auth": {"type": "kubeconfig", "key": "test-kubeconfig"}, "namespaces": ["ns-c"]},
                "profile": {"provider": "aws", "instanceType": "c5.large", "location": "FRA", "lifespan": 43800}
              }
            }""").when().post("/api/assets").then().statusCode(201);

        JsonNode declared = this.declared();
        assertEquals("team-a", declared.get("environments").get("ns-c").get("workspace").asString());
        assertEquals("acme", declared.get("workspaces").get("team-a").get("name").asString());
        assertEquals("Team A's environments", declared.get("workspaces").get("team-a").get("description").asString());

        given().contentType(ContentType.JSON).body("""
            {"to": null, "environments": ["ns-c"]}""").queryParam("workspace", "team-a").when().post("/api/workspaces/move").then().statusCode(200);

        declared = this.declared();
        /* The default workspace: written as null or left out */
        JsonNode workspace = declared.get("environments").get("ns-c").get("workspace");
        assertTrue(workspace == null || workspace.isNull());
        assertTrue(declared.get("workspaces").isEmpty());
    }

    /** What the worker sends the aggregator when its declaration runs, as scheduled every minute. */
    private JsonNode declared()
    {
        this.backends.stream()
            .flatMap(backend -> backend.processes().stream())
            .filter(process -> process.id().equals("environment-declaration"))
            .findFirst().orElseThrow()
            .supply().run();
        return this.mapper.readTree(Aggregator.DECLARED.getLast());
    }

    private Set<String> declaredAssetIds()
    {
        return this.declared().get("environments").valueStream()
            .flatMap(environment -> environment.get("assets").valueStream())
            .map(asset -> asset.get("id").asString())
            .collect(Collectors.toSet());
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
                "settings": {"auth": {"type": "kubeconfig", "key": "%3$s"}, "namespaces": ["%1$s"]},
                "profile": {"provider": "aws", "instanceType": "c5.large", "location": "FRA", "lifespan": 43800}
              }
            }""".formatted(namespace, id, kubeconfigKey));
    }

    private ValidatableResponse asset(String body)
    {
        return given().contentType(ContentType.JSON).body(body).when().post("/api/assets").then();
    }

    private Set<String> sampledAssetIds(String environmentId)
    {
        return this.context.provide().environments().stream()
            .filter(environment -> environment.id().equals(environmentId))
            .flatMap(environment -> environment.assets().stream())
            .map(asset -> asset.identity().id())
            .collect(Collectors.toSet());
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
                "wombat.worker.aggregator.api-key", "unused",
                "wombat.worker.environments.api", "true"
            );
        }

        @Override
        public List<TestResourceEntry> testResources()
        {
            return List.of(new TestResourceEntry(Aggregator.class));
        }
    }

    /** Accepts every declaration, and keeps them. */
    public static class Aggregator implements QuarkusTestResourceLifecycleManager
    {
        static final List<String> DECLARED = new CopyOnWriteArrayList<>();

        private HttpServer server;

        @Override
        public Map<String, String> start()
        {
            try {
                this.server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            }
            catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            this.server.createContext("/api/workers/test-worker/environments", this::accept);
            this.server.start();
            return Map.of("wombat.worker.aggregator.url", "http://localhost:" + this.server.getAddress().getPort());
        }

        private void accept(HttpExchange exchange) throws IOException
        {
            DECLARED.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body = "{\"status\": {\"message\": \"Success\"}}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        }

        @Override
        public void stop()
        {
            this.server.stop(0);
        }
    }
}
