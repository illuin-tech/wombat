package tech.illuin.wombat.endpoint;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetInferredProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetInferredProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetRepository;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentRepository;
import tech.illuin.wombat.engine.workspace.persistence.WorkspaceRepository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertFalse;

@QuarkusTest
class EnvironmentControllerTest
{
    private static final String CREATED = "env-controller";
    private static final String WORKSPACE = "env-controller-ws";
    /* Named in the reverse order of their ids, to tell the name order from the id order */
    private static final List<String> LISTED = List.of("env-listing-c", "env-listing-b", "env-listing-a");

    @Inject EnvironmentRepository environments;
    @Inject AssetRepository assets;
    @Inject AssetConfigHistoryRepository history;
    @Inject WorkspaceRepository workspaces;
    @Inject AssetInferredProfileHistoryRepository resolved;

    @AfterEach
    void clean()
    {
        QuarkusTransaction.requiringNew().run(() -> this.resolved.findByAsset("test-llm", "test").forEach(this.resolved::delete));
        List<String> created = new ArrayList<>(LISTED);
        created.add(CREATED);
        ContextControllerCleanup.clean(this.environments, this.assets, this.history, created, List.of("env-controller-asset"));
        ContextControllerCleanup.cleanWorkspaces(this.workspaces, List.of(WORKSPACE));
    }

    @Test
    void list_returnsReconciledEnvironments()
    {
        String response = given()
            .when().get("/api/environments")
            .then()
            .statusCode(200)
            .body("payload.id", hasItem("test"))
            .body("payload.find { it.id == 'test' }.name", is("test"))
            .body("payload.find { it.id == 'test' }.uuid", notNullValue())
            .body("payload.find { it.id == 'test' }.provisioned", is(true))
            .body("payload.find { it.id == 'test' }.'createdAt'", notNullValue())
            .body("payload.find { it.id == 'test' }.'disabledAt'", nullValue())
            .body("payload.find { it.id == 'test' }.assets.id", hasItem("test-cluster"))
            .body("payload.find { it.id == 'test' }.assets.id", hasItem("test-llm"))
            .body("payload.find { it.id == 'test' }.assets.find { it.id == 'test-cluster' }.settings.namespaces", hasItem("test-ns"))
            .body("payload.find { it.id == 'test' }.assets.find { it.id == 'test-cluster' }.environmentId", is("test"))
            .body("payload.find { it.id == 'test' }.assets.find { it.id == 'test-cluster' }.profile.'instanceType'", is("wombat:c5.large"))
            .body("payload.find { it.id == 'test' }.assets.find { it.id == 'test-cluster' }.provisioned", is(true))
            .body("payload.find { it.id == 'test' }.assets.find { it.id == 'test-cluster' }.'createdAt'", notNullValue())
            .extract().asString();
        assertFalse(response.contains("\"environment-id\""));
        assertFalse(response.contains("\"instance-type\""));
    }

    @Test
    void list_filtersByTextAndStatus_byName()
    {
        this.createListed();

        given().queryParam("q", "ENV-LISTING")
            .when().get("/api/environments")
            .then()
            .statusCode(200)
            .body("payload.id", contains("env-listing-c", "env-listing-b", "env-listing-a"))
            .body("status.metadata.total", is(3));
        given().queryParam("q", "listing").queryParam("status", "disabled")
            .when().get("/api/environments")
            .then()
            .statusCode(200)
            .body("payload.id", contains("env-listing-a"))
            .body("status.metadata.total", is(1));
        given().queryParam("status", "provisioned")
            .when().get("/api/environments")
            .then()
            .statusCode(200)
            .body("payload.id", hasItem("test"))
            .body("payload.id", not(hasItem("env-listing-c")));
        given().queryParam("status", "provisioned").queryParam("status", "disabled")
            .when().get("/api/environments")
            .then()
            .statusCode(200)
            .body("payload.id", hasItem("test"))
            .body("payload.id", hasItem("env-listing-a"))
            .body("payload.id", not(hasItem("env-listing-c")));
    }

    @Test
    void list_slicesTheMatches_countingThemAll()
    {
        this.createListed();

        given().queryParam("q", "env-listing").queryParam("offset", 1).queryParam("limit", 1)
            .when().get("/api/environments")
            .then()
            .statusCode(200)
            .body("payload.id", contains("env-listing-b"))
            .body("status.metadata.total", is(3));
    }

    @Test
    void list_matchesWildcardsLiterally()
    {
        given().queryParam("q", "%")
            .when().get("/api/environments")
            .then()
            .statusCode(200)
            .body("payload", empty())
            .body("status.metadata.total", is(0));
    }

    @Test
    void list_refusesAnUnknownStatusOrSlice()
    {
        given().queryParam("status", "sleeping").when().get("/api/environments").then().statusCode(400);
        given().queryParam("limit", 0).when().get("/api/environments").then().statusCode(400);
        given().queryParam("offset", -1).when().get("/api/environments").then().statusCode(400);
    }

    @Test
    void get_byIdAndUuid()
    {
        String uuid = given()
            .when().get("/api/environments/test")
            .then()
            .statusCode(200)
            .body("payload.id", is("test"))
            .body("payload.provisioned", is(true))
            .body("payload.assets.id", hasItem("test-llm"))
            .extract().path("payload.uuid");

        given().when().get("/api/environments/" + uuid + "/uuid").then().statusCode(200).body("payload.id", is("test"));
    }

    @Test
    void get_unknown_returns404()
    {
        given().when().get("/api/environments/does-not-exist").then().statusCode(404);
        given().when().get("/api/environments/does-not-exist/uuid").then().statusCode(404);
    }

    @Test
    void create_update_delete()
    {
        String uuid = this.create(CREATED)
            .then()
            .statusCode(201)
            .body("payload.id", is(CREATED))
            .body("payload.name", is("Env controller"))
            .body("payload.description", is("Described"))
            .body("payload.provisioned", is(false))
            .body("payload.disabledAt", nullValue())
            .extract().path("payload.uuid");

        given().contentType(ContentType.JSON)
            .body(Map.of("name", "Renamed", "disabled", true))
            .when().put("/api/environments/" + CREATED)
            .then()
            .statusCode(200)
            .body("payload.name", is("Renamed"))
            .body("payload.description", nullValue())
            .body("payload.disabledAt", notNullValue());

        given().when().get("/api/environments/" + uuid + "/uuid").then().statusCode(200).body("payload.name", is("Renamed"));

        given().when().delete("/api/environments/" + CREATED).then().statusCode(204);

        given().when().get("/api/environments/" + CREATED).then().statusCode(404);
        given().when().get("/api/environments/" + uuid + "/uuid").then().statusCode(404);
        given().when().get("/api/environments").then().statusCode(200).body("payload.id", not(hasItem(CREATED)));
        given().when().delete("/api/environments/" + CREATED).then().statusCode(404);
    }

    @Test
    void create_invalidPayload_returns400()
    {
        this.create("Not A Slug").then().statusCode(400);
        given().contentType(ContentType.JSON)
            .body(Map.of("id", CREATED))
            .when().post("/api/environments")
            .then().statusCode(400);
    }

    @Test
    void create_existing_returns409()
    {
        this.create("test").then().statusCode(409);
        this.create(CREATED).then().statusCode(201);
        this.create(CREATED).then().statusCode(409);
    }

    @Test
    void updateAndDelete_provisioned_return409()
    {
        given().contentType(ContentType.JSON)
            .body(Map.of("name", "test"))
            .when().put("/api/environments/test")
            .then().statusCode(409);
        given().when().delete("/api/environments/test").then().statusCode(409);
    }

    @Test
    void update_unknown_returns404()
    {
        given().contentType(ContentType.JSON)
            .body(Map.of("name", "Nope"))
            .when().put("/api/environments/does-not-exist")
            .then().statusCode(404);
    }

    @Test
    void delete_holdingAssets_returns409()
    {
        this.create(CREATED).then().statusCode(201);
        Map<String, Object> properties = AssetControllerTest.properties();
        given().contentType(ContentType.JSON)
            .body(AssetControllerTest.createBody("env-controller-asset", CREATED, properties))
            .when().post("/api/assets")
            .then().statusCode(201);

        given().when().delete("/api/environments/" + CREATED).then().statusCode(409);
    }

    @Test
    void history_returnsCreateEntryForReconciledAsset()
    {
        given()
            .when().get("/api/environments/test/assets/test-llm/history")
            .then()
            .statusCode(200)
            .body("payload.action", hasItem("CREATE"))
            .body("payload.find { it.action == 'CREATE' }.snapshot.id", is("test-llm"))
            .body("payload.find { it.action == 'CREATE' }.changedAt", notNullValue());
    }

    /* Three rows: a profile, another, then a gap after an edit; a page of two compares its last one with the row beyond */
    @Test
    void resolvedProfiles_areServedNewestFirst_aPageAtATime()
    {
        Instant t0 = Instant.parse("2026-01-01T00:00:00Z");
        String origin = "{\"name\":\"NODES\",\"label\":\"Inferred from nodes\",\"description\":\"From the nodes\"}";
        QuarkusTransaction.requiringNew().run(() -> {
            this.resolved.append(AssetInferredProfileHistory.of("test-llm", "test", t0, "{\"type\":\"server\",\"nodeCount\":1}", origin, "[\"No lifespan set\"]"));
            this.resolved.append(AssetInferredProfileHistory.of("test-llm", "test", t0.plusSeconds(60), "{\"type\":\"server\",\"nodeCount\":3}", origin, "[\"No lifespan set\"]"));
            this.resolved.append(AssetInferredProfileHistory.gap("test-llm", "test", t0.plusSeconds(120)));
        });

        given().queryParam("limit", 2)
            .when().get("/api/environments/test/assets/test-llm/resolved-profiles")
            .then()
            .statusCode(200)
            .body("status.metadata.total", is(3))
            .body("payload.validFrom", contains("2026-01-01T00:02:00Z", "2026-01-01T00:01:00Z"))
            .body("payload[0].profile", nullValue())
            .body("payload[0].changes", nullValue())
            .body("payload[1].profile.nodeCount", is(3))
            .body("payload[1].origin.label", is("Inferred from nodes"))
            .body("payload[1].warnings", contains("No lifespan set"))
            .body("payload[1].changes.path", contains("profile.nodeCount"));

        given().queryParam("offset", 2).queryParam("limit", 2)
            .when().get("/api/environments/test/assets/test-llm/resolved-profiles")
            .then()
            .statusCode(200)
            .body("payload.validFrom", contains("2026-01-01T00:00:00Z"))
            .body("payload[0].changes", nullValue());
    }

    @Test
    void resolvedProfiles_unknownAsset_returns404()
    {
        given().when().get("/api/environments/test/assets/does-not-exist/resolved-profiles").then().statusCode(404);
    }

    @Test
    void history_unknownEnvironment_returns404()
    {
        given()
            .when().get("/api/environments/does-not-exist/assets/whatever/history")
            .then()
            .statusCode(404);
    }

    /* env-listing-c, -b and -a, named Listing A, B and C; env-listing-a is disabled */
    @Test
    void workspace_scopesEveryEndpoint()
    {
        given().contentType(ContentType.JSON).body(Map.of("id", WORKSPACE, "name", "Env controller")).when().post("/api/workspaces").then().statusCode(201);
        given().queryParam("workspace", WORKSPACE).contentType(ContentType.JSON).body(Map.of("id", CREATED, "name", "In a workspace"))
            .when().post("/api/environments")
            .then()
            .statusCode(201)
            .body("payload.workspaceId", is(WORKSPACE));

        given().when().get("/api/environments")
            .then()
            .statusCode(200)
            .body("payload.id", hasItem("test"))
            .body("payload.id", not(hasItem(CREATED)));
        given().queryParam("workspace", WORKSPACE).when().get("/api/environments")
            .then()
            .statusCode(200)
            .body("payload.id", contains(CREATED))
            .body("status.metadata.total", is(1));

        given().when().get("/api/environments/" + CREATED).then().statusCode(404);
        given().contentType(ContentType.JSON).body(Map.of("name", "Renamed")).when().put("/api/environments/" + CREATED).then().statusCode(404);
        given().when().delete("/api/environments/" + CREATED).then().statusCode(404);
        given().queryParam("workspace", WORKSPACE).when().get("/api/environments/test").then().statusCode(404);
        given().queryParam("workspace", WORKSPACE).when().get("/api/environments/" + CREATED)
            .then()
            .statusCode(200)
            .body("payload.workspaceId", is(WORKSPACE));
        given().when().get("/api/environments/test").then().statusCode(200).body("payload.workspaceId", nullValue());
    }

    private void createListed()
    {
        for (int i = 0; i < LISTED.size(); i++)
        {
            Map<String, Object> body = new HashMap<>();
            body.put("id", LISTED.get(i));
            body.put("name", "Listing " + (char) ('A' + i));
            body.put("disabled", i == LISTED.size() - 1);
            given().contentType(ContentType.JSON).body(body).when().post("/api/environments").then().statusCode(201);
        }
    }

    private io.restassured.response.Response create(String id)
    {
        Map<String, Object> body = new HashMap<>();
        body.put("id", id);
        body.put("name", "Env controller");
        body.put("description", "Described");
        return given().contentType(ContentType.JSON).body(body).when().post("/api/environments");
    }
}
