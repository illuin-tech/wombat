package tech.illuin.wombat.endpoint;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.engine.simulation.persistence.SimulationAssetRepository;
import tech.illuin.wombat.engine.simulation.persistence.SimulationRepository;
import tech.illuin.wombat.engine.workspace.persistence.WorkspaceRepository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The test profile provisions the environment {@code test}, holding the assets {@code test-llm} and
 * {@code test-cluster}, which the simulations copy.
 */
@QuarkusTest
class SimulationSandboxControllerTest
{
    private static final String CREATED = "sim-controller";
    private static final String DUPLICATED = "sim-controller-copy";
    private static final String WORKSPACE = "sim-controller-ws";

    @Inject SimulationRepository simulations;
    @Inject SimulationAssetRepository simulationAssets;
    @Inject WorkspaceRepository workspaces;

    @AfterEach
    void clean()
    {
        clean(this.simulations, this.simulationAssets, List.of(CREATED, DUPLICATED));
        ContextControllerCleanup.cleanWorkspaces(this.workspaces, List.of(WORKSPACE));
    }

    @Test
    void create_update_delete()
    {
        this.create(CREATED, Map.of())
            .then()
            .statusCode(201)
            .body("payload.id", is(CREATED))
            .body("payload.name", is("Sim controller"))
            .body("payload.description", is("Described"))
            .body("payload.referenceWindow", is("MONTH"))
            .body("payload.sourceEnvironmentId", nullValue())
            .body("payload.createdAt", notNullValue())
            .body("payload.assets", empty());

        given().contentType(ContentType.JSON)
            .body(Map.of("name", "Renamed", "notes", "Assumes **10k** users", "referenceWindow", "YEAR"))
            .when().put("/api/simulation/sandbox/" + CREATED)
            .then()
            .statusCode(200)
            .body("payload.name", is("Renamed"))
            .body("payload.description", nullValue())
            .body("payload.notes", is("Assumes **10k** users"))
            .body("payload.referenceWindow", is("YEAR"));

        given().when().get("/api/simulation/sandbox/" + CREATED).then().statusCode(200).body("payload.name", is("Renamed"));
        given().when().get("/api/simulation/sandbox").then().statusCode(200)
            .body("payload.find { it.id == '" + CREATED + "' }.assetCount", is(0))
            .body("payload.find { it.id == '" + CREATED + "' }.notes", nullValue());

        given().when().delete("/api/simulation/sandbox/" + CREATED).then().statusCode(204);

        given().when().get("/api/simulation/sandbox/" + CREATED).then().statusCode(404);
        given().when().get("/api/simulation/sandbox").then().statusCode(200).body("payload.id", not(hasItem(CREATED)));
        given().when().delete("/api/simulation/sandbox/" + CREATED).then().statusCode(404);
    }

    @Test
    void create_copiesThePickedAssetsOfTheSourceEnvironment()
    {
        this.create(CREATED, Map.of("sourceEnvironmentId", "test", "assetIds", List.of("test-llm")))
            .then()
            .statusCode(201)
            .body("payload.sourceEnvironmentId", is("test"))
            .body("payload.sourceEnvironmentName", is("test"))
            .body("payload.assets", hasSize(1))
            .body("payload.assets[0].id", is("test-llm"))
            .body("payload.assets[0].simulationId", is(CREATED))
            .body("payload.assets[0]", not(hasKey("environmentId")))
            .body("payload.assets[0].name", is("test-llm"))
            .body("payload.assets[0].source.assetId", is("test-llm"))
            .body("payload.assets[0].source.environmentId", is("test"))
            .body("payload.assets[0].source.status", is("in-sync"))
            .body("payload.assets[0].source.syncedAt", notNullValue())
            .body("payload.assets[0].profile.models[0].model", is("wombat:mistral-large-latest"));

        given().when().get("/api/simulation/sandbox").then().statusCode(200)
            .body("payload.find { it.id == '" + CREATED + "' }.assetCount", is(1))
            .body("payload.find { it.id == '" + CREATED + "' }.sourceEnvironmentName", is("test"));
    }

    @Test
    void list_filtersByTextOrSourceEnvironmentName_andSlices()
    {
        this.create(CREATED, Map.of("sourceEnvironmentId", "test")).then().statusCode(201);
        this.create(DUPLICATED, Map.of()).then().statusCode(201);

        given().queryParam("q", "SIM-CONTROLLER").when().get("/api/simulation/sandbox").then().statusCode(200)
            .body("payload.id", contains(CREATED, DUPLICATED))
            .body("status.metadata.total", is(2));
        /* The source environment is named "test" */
        given().queryParam("q", "test").when().get("/api/simulation/sandbox").then().statusCode(200)
            .body("payload.id", hasItem(CREATED))
            .body("payload.id", not(hasItem(DUPLICATED)));
        given().queryParam("q", "sim-controller").queryParam("offset", 1).queryParam("limit", 1)
            .when().get("/api/simulation/sandbox").then().statusCode(200)
            .body("payload.id", contains(DUPLICATED))
            .body("status.metadata.total", is(2));
        given().queryParam("limit", 201).when().get("/api/simulation/sandbox").then().statusCode(400);
    }

    @Test
    void create_isAllOrNothing()
    {
        this.create(CREATED, Map.of("sourceEnvironmentId", "test", "assetIds", List.of("test-llm", "does-not-exist"))).then().statusCode(404);

        given().when().get("/api/simulation/sandbox/" + CREATED).then().statusCode(404);
    }

    @Test
    void create_invalidPayload_returns400()
    {
        this.create("Not A Slug", Map.of()).then().statusCode(400);
        this.create(CREATED, Map.of("assetIds", List.of("test-llm"))).then().statusCode(400);
        this.create(CREATED, Map.of("referenceWindow", "FORTNIGHT")).then().statusCode(400);
        given().contentType(ContentType.JSON).body(Map.of("id", CREATED)).when().post("/api/simulation/sandbox").then().statusCode(400);
    }

    @Test
    void create_unknownSource_returns404()
    {
        this.create(CREATED, Map.of("sourceEnvironmentId", "does-not-exist")).then().statusCode(404);
        this.create(CREATED, Map.of("sourceEnvironmentId", "test", "assetIds", List.of("does-not-exist"))).then().statusCode(404);
    }

    @Test
    void create_existing_returns409()
    {
        this.create(CREATED, Map.of()).then().statusCode(201);
        this.create(CREATED, Map.of()).then().statusCode(409);
    }

    @Test
    void update_unknown_returns404()
    {
        given().contentType(ContentType.JSON)
            .body(Map.of("name", "Nope", "referenceWindow", "DAY"))
            .when().put("/api/simulation/sandbox/does-not-exist")
            .then().statusCode(404);
    }

    @Test
    void duplicate_keepsTheAssets_theirIdsAndSources()
    {
        this.create(CREATED, Map.of("sourceEnvironmentId", "test", "assetIds", List.of("test-llm", "test-cluster"), "notes", "Noted")).then().statusCode(201);

        given().contentType(ContentType.JSON)
            .body(Map.of("id", DUPLICATED, "name", "Sim controller (copy)"))
            .when().post("/api/simulation/sandbox/" + CREATED + "/duplicate")
            .then()
            .statusCode(201)
            .body("payload.id", is(DUPLICATED))
            .body("payload.name", is("Sim controller (copy)"))
            .body("payload.description", is("Described"))
            .body("payload.notes", is("Noted"))
            .body("payload.sourceEnvironmentId", is("test"))
            .body("payload.assets.id", is(List.of("test-cluster", "test-llm")))
            .body("payload.assets.simulationId", is(List.of(DUPLICATED, DUPLICATED)))
            .body("payload.assets.source.assetId", is(List.of("test-cluster", "test-llm")))
            .body("payload.assets.source.status", is(List.of("in-sync", "in-sync")));

        given().contentType(ContentType.JSON)
            .body(Map.of("id", DUPLICATED, "name", "Again"))
            .when().post("/api/simulation/sandbox/" + CREATED + "/duplicate")
            .then().statusCode(409);
        given().contentType(ContentType.JSON)
            .body(Map.of("id", "sim-controller-other", "name", "Nope"))
            .when().post("/api/simulation/sandbox/does-not-exist/duplicate")
            .then().statusCode(404);
    }

    @Test
    void delete_removesTheAssets()
    {
        this.create(CREATED, Map.of("sourceEnvironmentId", "test", "assetIds", List.of("test-llm"))).then().statusCode(201);

        given().when().delete("/api/simulation/sandbox/" + CREATED).then().statusCode(204);

        /* SQLite does not enforce the foreign key's cascade: the service deletes them */
        assertTrue(QuarkusTransaction.requiringNew().call(() -> this.simulationAssets.findBySimulation(CREATED)).isEmpty());
        this.create(CREATED, Map.of()).then().statusCode(201).body("payload.assets", empty());
    }

    @Test
    void openApi_describesTheSandbox_andTheEvaluationsAsServed()
    {
        given().queryParam("format", "json")
            .when().get("/api/openapi")
            .then()
            .statusCode(200)
            .body("paths.'/api/simulation/sandbox/{id}'.keySet()", hasItems("get", "put", "delete"))
            .body("paths.'/api/simulation/sandbox/{id}/assets/{assetId}/sync'.post.responses.keySet()", hasItems("200", "404", "409"))
            .body("paths.'/api/simulation/sandbox/{id}/evaluation'.post.requestBody.required", is(false))
            .body("components.schemas.SimulationEvaluation.properties.keySet()", hasItems("window", "factors", "totals", "assets"))
            /* A result is an impact or a cost, told apart by the type the mapper serves */
            .body("components.schemas.AssetResult.properties.result.items.'$ref'", is("#/components/schemas/AssetEvaluationSchema"))
            .body("components.schemas.AssetImpact.properties.keySet()", hasItem("type"))
            .body("components.schemas.AssetCost.properties.keySet()", hasItem("type"))
            .body("components.schemas.SimulationAssetInfo.properties.keySet()", hasItem("source"))
            /* A cost is an amount per currency code */
            .body("components.schemas.Scaled.properties.cost.'$ref'", is("#/components/schemas/Money"))
            .body("components.schemas.Money.type", is("object"))
            .body("components.schemas.Money.additionalProperties.type", is("number"));
    }

    @Test
    void workspace_scopesEveryEndpoint_andCopiesComeFromItOnly()
    {
        given().contentType(ContentType.JSON).body(Map.of("id", WORKSPACE, "name", "Sim controller")).when().post("/api/workspaces").then().statusCode(201);
        given().queryParam("workspace", WORKSPACE).contentType(ContentType.JSON)
            .body(Map.of("id", CREATED, "name", "In a workspace", "sourceEnvironmentId", "test", "assetIds", List.of("test-llm")))
            .when().post("/api/simulation/sandbox")
            .then()
            .statusCode(409);
        given().queryParam("workspace", WORKSPACE).contentType(ContentType.JSON).body(Map.of("id", CREATED, "name", "In a workspace"))
            .when().post("/api/simulation/sandbox")
            .then()
            .statusCode(201)
            .body("payload.workspaceId", is(WORKSPACE));
        given().queryParam("workspace", WORKSPACE).contentType(ContentType.JSON).body(Map.of("sourceAssetId", "test-llm"))
            .when().post("/api/simulation/sandbox/" + CREATED + "/assets")
            .then()
            .statusCode(409);

        given().when().get("/api/simulation/sandbox").then().statusCode(200).body("payload.id", not(hasItem(CREATED)));
        given().queryParam("workspace", WORKSPACE).when().get("/api/simulation/sandbox")
            .then()
            .statusCode(200)
            .body("payload.id", contains(CREATED))
            .body("payload[0].workspaceId", is(WORKSPACE));
        given().when().get("/api/simulation/sandbox/" + CREATED).then().statusCode(404);
        given().when().get("/api/simulation/sandbox/" + CREATED + "/assets").then().statusCode(404);
        given().when().delete("/api/simulation/sandbox/" + CREATED).then().statusCode(404);

        given().queryParam("workspace", WORKSPACE).contentType(ContentType.JSON).body(Map.of("id", DUPLICATED, "name", "Copy"))
            .when().post("/api/simulation/sandbox/" + CREATED + "/duplicate")
            .then()
            .statusCode(201)
            .body("payload.workspaceId", is(WORKSPACE));
    }

    private io.restassured.response.Response create(String id, Map<String, Object> extra)
    {
        Map<String, Object> body = new HashMap<>(extra);
        body.put("id", id);
        body.put("name", "Sim controller");
        body.put("description", "Described");
        return given().contentType(ContentType.JSON).body(body).when().post("/api/simulation/sandbox");
    }

    /** Removes the simulations a test created through the API, with their assets. */
    static void clean(SimulationRepository simulations, SimulationAssetRepository simulationAssets, List<String> simulationIds)
    {
        QuarkusTransaction.requiringNew().run(() -> {
            for (String id : simulationIds)
            {
                simulationAssets.deleteBySimulation(id);
                simulations.findByIdOptional(id).ifPresent(simulations::delete);
            }
        });
    }
}
