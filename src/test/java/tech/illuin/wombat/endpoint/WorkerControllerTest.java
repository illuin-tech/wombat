package tech.illuin.wombat.endpoint;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.matchesPattern;

/** The workers an aggregator heard from, on {@code GET api/workers}: the worker ids are unique to this test, the registry outlives it. */
@QuarkusTest
@TestProfile(AggregatorProfile.class)
class WorkerControllerTest
{
    @Test
    void list_showsADeclaringWorker_asHealthy()
    {
        given().contentType(ContentType.JSON).body("{\"environments\": {}}")
            .when().put("/api/workers/listed-east/environments")
            .then().statusCode(200);

        given()
            .when().get("/api/workers")
            .then().statusCode(200)
            .body("payload.find { it.id == 'listed-east' }.health", is("HEALTHY"))
            .body("payload.find { it.id == 'listed-east' }.declaration.environments", hasSize(0))
            .body("payload.find { it.id == 'listed-east' }.info", is((Object) null))
            .body("payload.find { it.id == 'listed-east' }.lastPushAt", is((Object) null))
            .body("payload.find { it.id == 'listed-east' }.pushes", hasSize(0));
    }

    @Test
    void list_showsTheMetricsLost_byWindowAndAsset()
    {
        given().contentType(ContentType.JSON).body("""
            [{"asset": {"id": "a", "environmentId": "e", "name": "A", "type": "unknown.type"}, "window": {"start": "2023-11-14T22:15:00Z", "end": "2023-11-14T22:20:00Z"}, "data": {"family": "LLM", "serviceId": "chat", "provider": "mistralai", "model": "mistral-large-latest", "location": "FRA", "tokens": {"OUTPUT": 10}, "requests": 1}}]
            """)
            .when().post("/api/workers/listed-west/metrics")
            .then().statusCode(200);

        given()
            .when().get("/api/workers")
            .then().statusCode(200)
            .body("payload.find { it.id == 'listed-west' }.pushes[0].window", is("2023-11-14T22:15:00Z"))
            .body("payload.find { it.id == 'listed-west' }.pushes[0].saved", is(0))
            .body("payload.find { it.id == 'listed-west' }.pushes[0].lost", is(1))
            .body("payload.find { it.id == 'listed-west' }.pushedAssets[0].asset", is("a"))
            .body("payload.find { it.id == 'listed-west' }.pushedAssets[0].reason", containsString("unknown.type"));
    }

    @Test
    void metrics_serveTheAgeOfEachWorkersLastDeclaration()
    {
        given().contentType(ContentType.JSON).body("{\"environments\": {}}")
            .when().put("/api/workers/gauged-east/environments")
            .then().statusCode(200);

        given()
            .when().get("/q/metrics")
            .then().statusCode(200)
            .body(matchesPattern("(?s).*wombat_worker_declaration_age_seconds\\{[^}]*worker=\"gauged-east\".*"));
    }

    @Test
    void report_recordsWhatTheWorkerRuns_withTheModulesActiveHere()
    {
        given().contentType(ContentType.JSON).body("""
            {"version": "1.2.3", "instance": "reported-east-0", "startedAt": "2026-01-01T00:00:00Z", "heartbeat": "10s",
             "environmentsFile": "monitored/monitored-environments.yaml", "environmentsApi": true,
             "modules": [{"type": "tech.illuin.wombat-module.llm-static", "active": true}, {"type": "acme.unknown-module", "active": true}]}
            """)
            .when().put("/api/workers/reported-east")
            .then().statusCode(204);

        given()
            .when().get("/api/workers")
            .then().statusCode(200)
            .body("payload.find { it.id == 'reported-east' }.health", is("HEALTHY"))
            .body("payload.find { it.id == 'reported-east' }.info.version", is("1.2.3"))
            .body("payload.find { it.id == 'reported-east' }.info.environmentsApi", is(true))
            .body("payload.find { it.id == 'reported-east' }.info.modules.find { it.type == 'tech.illuin.wombat-module.llm-static' }.activeHere", is(true))
            .body("payload.find { it.id == 'reported-east' }.info.modules.find { it.type == 'acme.unknown-module' }.activeHere", is(false));
    }

    @Test
    void report_rejectsAnIncompleteInfo()
    {
        given().contentType(ContentType.JSON).body("{\"instance\": \"x\", \"modules\": []}")
            .when().put("/api/workers/incomplete-east")
            .then().statusCode(400);
    }

    @Test
    void app_servesTheAggregatorMode()
    {
        given()
            .when().get("/api/app")
            .then().statusCode(200)
            .body("payload.mode", is("aggregator"))
            .body("payload.version", notNullValue());
    }

    @Test
    void openApi_listsTheWorkersEndpoint()
    {
        given().queryParam("format", "json")
            .when().get("/api/openapi")
            .then().statusCode(200)
            .body("paths.'/api/workers'.keySet()", hasItem("get"))
            .body("paths.'/api/workers/{worker}'.keySet()", hasItem("put"));
    }
}
