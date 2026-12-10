package tech.illuin.wombat.endpoint;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetVersion;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistory;
import tech.illuin.wombat.core.asset.profile.RecordedProfilePeriod;
import tech.illuin.wombat.core.asset.profile.RecordedProfile;
import tech.illuin.wombat.core.context.WombatContextProvider;
import tech.illuin.wombat.engine.context.asset.RecordedVersionHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigurationHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.ProfileKind;
import tech.illuin.wombat.engine.context.asset.persistence.AssetRepository;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentRepository;
import tech.illuin.wombat.engine.workspace.persistence.WorkspaceRepository;
import tech.illuin.wombat.module.llm_static.LLMStaticModule;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The test profile provisions the environment {@code test}, holding the asset {@code test-llm}.
 */
@QuarkusTest
class AssetControllerTest
{
    private static final String ENVIRONMENT = "asset-controller-env";
    private static final String ASSET = "asset-controller-llm";
    private static final String WORKSPACE = "asset-controller-ws";
    private static final String WORKSPACE_ENVIRONMENT = "asset-controller-ws-env";

    @Inject EnvironmentRepository environments;
    @Inject AssetRepository assets;
    @Inject AssetProfileHistoryRepository profileHistory;
    @Inject AssetConfigurationHistoryRepository configurationHistory;
    @Inject WombatContextProvider context;
    @Inject WorkspaceRepository workspaces;
    @Inject RecordedVersionHistory recordedVersions;

    @BeforeEach
    void setUp()
    {
        this.clean();
        given().contentType(ContentType.JSON)
            .body(Map.of("id", ENVIRONMENT, "name", "Asset controller"))
            .when().post("/api/environments")
            .then().statusCode(201);
    }

    @AfterEach
    void clean()
    {
        ContextControllerCleanup.clean(this.environments, this.assets, this.profileHistory, this.configurationHistory, List.of(ENVIRONMENT, WORKSPACE_ENVIRONMENT), List.of(ASSET));
        ContextControllerCleanup.cleanWorkspaces(this.workspaces, List.of(WORKSPACE));
    }

    @Test
    void get_provisioned_byIdAndUuid()
    {
        String uuid = given()
            .when().get("/api/assets/test-llm")
            .then()
            .statusCode(200)
            .body("payload.id", is("test-llm"))
            .body("payload.environmentId", is("test"))
            .body("payload.type", is(LLMStaticModule.TYPE.name()))
            .body("payload.provisioned", is(true))
            .extract().path("payload.uuid");

        given().when().get("/api/assets/" + uuid + "/uuid").then().statusCode(200).body("payload.id", is("test-llm"));
    }

    @Test
    void get_unknown_returns404()
    {
        given().when().get("/api/assets/does-not-exist").then().statusCode(404);
        given().when().get("/api/assets/does-not-exist/uuid").then().statusCode(404);
    }

    @Test
    void list_filtersByEnvironment()
    {
        this.create(ASSET, ENVIRONMENT).then().statusCode(201);

        given().when().get("/api/assets").then().statusCode(200).body("payload.id", hasItems("test-llm", ASSET));
        given().queryParam("environmentId", ENVIRONMENT)
            .when().get("/api/assets")
            .then().statusCode(200).body("payload.id", is(List.of(ASSET)));
        given().queryParam("environmentId", "does-not-exist").when().get("/api/assets").then().statusCode(404);
    }

    @Test
    void create_update_delete()
    {
        String uuid = this.create(ASSET, ENVIRONMENT)
            .then()
            .statusCode(201)
            .body("payload.id", is(ASSET))
            .body("payload.environmentId", is(ENVIRONMENT))
            .body("payload.name", is("Asset controller LLM"))
            .body("payload.description", is("Described"))
            .body("payload.type", is(LLMStaticModule.TYPE.name()))
            .body("payload.provisioned", is(false))
            .body("payload.profile", notNullValue())
            .extract().path("payload.uuid");
        assertTrue(this.activeAssets().contains(ASSET));

        Map<String, Object> update = new HashMap<>();
        update.put("name", "Renamed");
        update.put("disabled", true);
        update.put("properties", properties());
        given().contentType(ContentType.JSON)
            .body(update)
            .when().put("/api/assets/" + ASSET)
            .then()
            .statusCode(200)
            .body("payload.name", is("Renamed"))
            .body("payload.description", nullValue())
            .body("payload.disabledAt", notNullValue());

        // Disabled: still served, but skipped by processing.
        given().when().get("/api/assets/" + uuid + "/uuid").then().statusCode(200).body("payload.name", is("Renamed"));
        assertFalse(this.activeAssets().contains(ASSET));

        given().when().delete("/api/assets/" + ASSET).then().statusCode(204);

        given().when().get("/api/assets/" + ASSET).then().statusCode(404);
        given().when().get("/api/assets").then().statusCode(200).body("payload.id", not(hasItem(ASSET)));
        // Its history outlives it, closed at its deletion
        given().when().get("/api/environments/" + ENVIRONMENT + "/assets/" + ASSET + "/history")
            .then().statusCode(200).body("payload.profiles", hasSize(1)).body("payload.profiles[0].validTo", notNullValue());
    }

    @Test
    void create_inAProvisionedEnvironment()
    {
        this.create(ASSET, "test").then().statusCode(201).body("payload.environmentId", is("test"));
    }

    @Test
    void create_invalidPayload_returns400()
    {
        this.create("Not A Slug", ENVIRONMENT).then().statusCode(400)
            .body("status.message", startsWith("Invalid request: id must only contain"))
            .body("status.metadata.violations[0].field", is("id"));

        Map<String, Object> missingProperties = createBody(ASSET, ENVIRONMENT, properties());
        missingProperties.remove("properties");
        given().contentType(ContentType.JSON).body(missingProperties).when().post("/api/assets").then().statusCode(400);

        Map<String, Object> unknownType = createBody(ASSET, ENVIRONMENT, properties());
        unknownType.put("type", "tech.illuin.unknown");
        given().contentType(ContentType.JSON).body(unknownType).when().post("/api/assets").then().statusCode(400)
            .body("status.message", startsWith("Unknown asset type tech.illuin.unknown"));

        Map<String, Object> invalidProperties = createBody(ASSET, ENVIRONMENT, Map.of("profile", Map.of("models", "not-a-list")));
        given().contentType(ContentType.JSON).body(invalidProperties).when().post("/api/assets").then().statusCode(400)
            .body("status.message", startsWith("Invalid properties for asset " + ASSET));
    }

    /** A provider is a term of any vocabulary: one Ecologits does not know is reported at evaluation, not refused */
    @Test
    @SuppressWarnings("unchecked")
    void create_withAProviderOfAnotherVocabulary()
    {
        Map<String, Object> properties = properties();
        Map<String, Object> profile = (Map<String, Object>) properties.get("profile");
        ((List<Map<String, Object>>) profile.get("models")).getFirst().put("provider", "openrouter:meta-llama");

        given().contentType(ContentType.JSON).body(createBody(ASSET, ENVIRONMENT, properties)).when().post("/api/assets")
            .then().statusCode(201).body("payload.profile.models[0].provider", is("openrouter:meta-llama"));
    }

    @Test
    void create_unknownEnvironment_returns404()
    {
        this.create(ASSET, "does-not-exist").then().statusCode(404);
    }

    @Test
    void create_existing_returns409()
    {
        this.create("test-llm", ENVIRONMENT).then().statusCode(409);
        this.create(ASSET, ENVIRONMENT).then().statusCode(201);
        this.create(ASSET, ENVIRONMENT).then().statusCode(409);
    }

    @Test
    void updateAndDelete_provisioned_return409()
    {
        given().contentType(ContentType.JSON)
            .body(Map.of("name", "Test LLM", "properties", properties()))
            .when().put("/api/assets/test-llm")
            .then().statusCode(409);
        given().when().delete("/api/assets/test-llm").then().statusCode(409);
    }

    @Test
    void history_keepsTheVersionOfAnAsset_andClosesItOnDeletion()
    {
        this.create(ASSET, ENVIRONMENT).then().statusCode(201);
        Asset asset = this.context.provide().environments().stream()
            .flatMap(environment -> environment.assets().stream())
            .filter(candidate -> candidate.identity().id().equals(ASSET))
            .findFirst()
            .orElseThrow();
        Instant now = Instant.now();
        TimeRange today = TimeRange.between(now.minus(Duration.ofDays(1)), now.plus(Duration.ofDays(1)));

        List<AssetVersion> versions = this.recordedVersions.versions(asset, today);
        assertEquals(1, versions.size());
        assertEquals(asset.profile(), versions.getFirst().profile());
        assertEquals(asset.configuration(), versions.getFirst().configuration());
        assertEquals(Instant.MAX, versions.getFirst().range().end());

        // A change keeping the profile and the configuration keeps its version
        given().contentType(ContentType.JSON)
            .body(Map.of("name", "Renamed", "properties", properties()))
            .when().put("/api/assets/" + ASSET)
            .then().statusCode(200);
        assertEquals(versions, this.recordedVersions.versions(asset, today));

        // A profile inferred from the declared one is handed back as its module recorded it, until the asset is deleted
        AssetProfileHistory declared = this.profileHistory.findOpen(ASSET, ENVIRONMENT, ProfileKind.DECLARED).orElseThrow();
        RecordedProfile inferred = new RecordedProfile("acme.v1", "{\"cpu\":4}");
        this.profileHistory.open(AssetProfileHistory.inferred(declared, inferred, declared.validFrom));
        AssetVersion versionToday = AssetVersion.current(asset, today);
        assertEquals(List.of(inferred), this.recordedVersions.inferred(asset, versionToday).stream().map(RecordedProfilePeriod::profile).toList());

        given().when().delete("/api/assets/" + ASSET).then().statusCode(204);
        List<AssetVersion> deleted = this.recordedVersions.versions(asset, today);
        assertEquals(1, deleted.size());
        assertTrue(deleted.getFirst().range().end().isBefore(Instant.MAX));
        List<RecordedProfilePeriod> deletedInferred = this.recordedVersions.inferred(asset, versionToday);
        assertEquals(1, deletedInferred.size());
        assertTrue(deletedInferred.getFirst().range().end().isBefore(Instant.MAX));
    }

    @Test
    void update_unknown_returns404()
    {
        given().contentType(ContentType.JSON)
            .body(Map.of("name", "Nope", "properties", properties()))
            .when().put("/api/assets/does-not-exist")
            .then().statusCode(404);
    }

    @Test
    void workspace_scopesEveryEndpoint_throughTheAssetsEnvironment()
    {
        Map<String, Object> properties = properties();
        given().contentType(ContentType.JSON).body(Map.of("id", WORKSPACE, "name", "Asset controller")).when().post("/api/workspaces").then().statusCode(201);
        given().queryParam("workspace", WORKSPACE).contentType(ContentType.JSON).body(Map.of("id", WORKSPACE_ENVIRONMENT, "name", "In a workspace"))
            .when().post("/api/environments")
            .then()
            .statusCode(201);

        given().contentType(ContentType.JSON).body(createBody(ASSET, WORKSPACE_ENVIRONMENT, properties)).when().post("/api/assets").then().statusCode(404);
        given().queryParam("workspace", WORKSPACE).contentType(ContentType.JSON).body(createBody(ASSET, WORKSPACE_ENVIRONMENT, properties))
            .when().post("/api/assets")
            .then()
            .statusCode(201);

        given().when().get("/api/assets/" + ASSET).then().statusCode(404);
        given().when().delete("/api/assets/" + ASSET).then().statusCode(404);
        given().when().get("/api/assets").then().statusCode(200).body("payload.id", hasItem("test-llm")).body("payload.id", not(hasItem(ASSET)));
        given().queryParam("workspace", WORKSPACE).when().get("/api/assets").then().statusCode(200).body("payload.id", contains(ASSET));
        given().queryParam("workspace", WORKSPACE).when().get("/api/assets/" + ASSET).then().statusCode(200);
        given().queryParam("workspace", WORKSPACE).when().get("/api/assets/test-llm").then().statusCode(404);
    }

    private io.restassured.response.Response create(String id, String environmentId)
    {
        return given().contentType(ContentType.JSON).body(createBody(id, environmentId, properties())).when().post("/api/assets");
    }

    static Map<String, Object> createBody(String id, String environmentId, Map<String, Object> properties)
    {
        Map<String, Object> body = new HashMap<>();
        body.put("id", id);
        body.put("environmentId", environmentId);
        body.put("name", "Asset controller LLM");
        body.put("type", LLMStaticModule.TYPE.name());
        body.put("description", "Described");
        body.put("properties", properties);
        return body;
    }

    /** The type-specific properties of the provisioned llm-static asset, as the API serves them. */
    static Map<String, Object> properties()
    {
        Map<String, Object> asset = new HashMap<>(given().when().get("/api/assets/test-llm").then().statusCode(200).extract().path("payload"));
        for (String key : List.of("id", "environmentId", "name", "type", "uuid", "owner", "description", "provisioned", "createdAt", "updatedAt", "disabledAt", "deletedAt"))
            asset.remove(key);
        return asset;
    }

    private List<String> activeAssets()
    {
        return this.context.provide().environments().stream()
            .flatMap(environment -> environment.assets().stream())
            .map(asset -> asset.identity().id())
            .toList();
    }
}
