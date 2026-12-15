package tech.illuin.wombat.endpoint;

import jakarta.inject.Inject;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.transaction.Transactional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.module.boavizta.connector.BoaviztaClient;
import tech.illuin.wombat.engine.connector.boavizta.BoaviztaTestData;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.activity.commons.PowerComponent;
import tech.illuin.wombat.core.activity.commons.PowerDraw;
import tech.illuin.wombat.core.activity.commons.PowerState;
import tech.illuin.wombat.core.source.data.KubernetesData;
import tech.illuin.wombat.module.ecologits.connector.EcologitsClient;
import tech.illuin.wombat.engine.connector.ecologits.EcologitsTestData;
import tech.illuin.wombat.engine.term.persistence.TermRepository;
import tech.illuin.wombat.engine.impact.kubernetes.KubernetesMetricRepository;
import tech.illuin.wombat.engine.workspace.persistence.WorkspaceRepository;
import tech.illuin.wombat.persistence.model.KubernetesMetricEntity;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.startsWith;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;

@QuarkusTest
class ImpactControllerTest
{
    @Inject BoaviztaClient boaviztaClient;
    @Inject EcologitsClient ecologitsClient;
    @Inject KubernetesMetricRepository datapointRepository;
    @Inject TermRepository terms;
    @Inject WorkspaceRepository workspaces;

    private static final String WORKSPACE = "impact-controller-ws";

    @BeforeEach
    @Transactional
    void seedMetrics()
    {
        datapointRepository.deleteAll();
        Mockito.reset(boaviztaClient, ecologitsClient);
        Mockito.when(boaviztaClient.getInstanceConfig(any(), any())).thenReturn(BoaviztaTestData.fakeInstanceConfig(8));
        Mockito.when(boaviztaClient.getInstanceImpact(anyBoolean(), anyInt(), any(), any())).thenReturn(BoaviztaTestData.fakeImpactResponse());
        Mockito.when(ecologitsClient.estimate(any())).thenReturn(EcologitsTestData.fakeEstimation());
        EcologitsTestData.listModels(terms);

        datapointRepository.save(metricRow(1_000L, "podA", "api", 100.0));
        datapointRepository.save(metricRow(1_000L, "podA", "worker", 300.0));
    }

    @AfterEach
    void cleanWorkspaces()
    {
        ContextControllerCleanup.cleanWorkspaces(this.workspaces, List.of(WORKSPACE));
    }

    @Test
    void workspace_holdsTheEnvironmentsEvaluated()
    {
        given().contentType(ContentType.JSON).body(Map.of("id", WORKSPACE, "name", "Impact controller")).when().post("/api/workspaces").then().statusCode(201);

        given().when().get("/api/impact/environments").then().statusCode(200).body("payload.id", hasItem("test"));
        given().queryParam("workspace", WORKSPACE).when().get("/api/impact/environments").then().statusCode(200).body("payload", empty());
        given().queryParam("workspace", WORKSPACE).when().get("/api/impact/environments/test/assets").then().statusCode(404);
        given().queryParam("workspace", WORKSPACE).contentType(ContentType.JSON)
            .body("{ \"environments\": [ { \"id\": \"test\" } ] }")
            .when().post("/api/impact")
            .then()
            .statusCode(400)
            .body("status.metadata.reason", is(ImpactController.NO_DATA_REASON));
        given().queryParam("workspace", WORKSPACE).contentType(ContentType.JSON).body("{}")
            .when().post("/api/impact/timeline")
            .then()
            .statusCode(400)
            .body("status.metadata.reason", is(ImpactController.NO_DATA_REASON));
    }

    private static KubernetesMetricEntity metricRow(long instantMs, String pod, String container, double cpu)
    {
        KubernetesMetricEntity row = new KubernetesMetricEntity();
        row.instantMs = instantMs;
        row.windowMs = 3_600_000L;
        row.compacted = true;
        row.assign(new AssetIdentity("test-cluster", "test", "tech.illuin.wombat-module.kubernetes-api"));
        row.data = new KubernetesData(container, "test-cluster", "test-ns", pod, cpu, 0.0);
        row.cpuNanocores = cpu;
        return row;
    }

    @Test
    void getImpact_withExplicitAssetId_returnsFootprintForThatAsset()
    {
        String body = """
            {
              "sourceTimeRange": { "start": "1970-01-01T00:00:00Z", "end": "1970-01-01T00:00:10Z" },
              "environments": [ { "id": "test", "assets": [ { "id": "test-cluster" } ] } ]
            }
            """;

        given()
            .contentType("application/json").body(body)
            .when().post("/api/impact")
            .then()
            .statusCode(200)
            .body("payload.size()", is(1))
            .body("payload[0].assetIdentity.id", is("test-cluster"))
            .body("payload[0].assetIdentity.environmentId", is("test"))
            .body("payload[0].provider", is("BOAVIZTA"))
            .body("payload[0].footprint.gwp", notNullValue())
            .body("payload[0].serviceImpacts.size()", greaterThan(0))
            .body("payload[0].serviceImpacts[0].assetType.name", is("tech.illuin.wombat-module.kubernetes-api"))
            .body("payload[0].profileOrigin.name", is("DECLARED"))
            .body("payload[0].profileOrigin.label", is("Declared"))
            .body("payload[0].warnings.size()", is(0))
            .body("status.metadata." + ImpactController.FAILURES_KEY + ".size()", is(0));
    }

    /*
     * test-cluster runs on cloud instances, whose evaluation keeps the CPU-load model and says so. A range of its own,
     * the other tests' activity being cached for theirs.
     */
    @Test
    void getImpact_withMeasuredPowerOnCloudInstances_warnsThatItIsNotUsed()
    {
        KubernetesMetricEntity row = metricRow(1_000L, "podB", "api", 100.0);
        row.data = new KubernetesData("api", "test-cluster", "test-ns", "podB", 100.0, 0.0, PowerDraw.of(PowerDraw.Part.of(PowerComponent.CPU, PowerState.ACTIVE_ONLY, 12.0)), Money.NONE);
        row.powerWatts = 12.0;
        datapointRepository.save(row);
        String body = """
            {
              "sourceTimeRange": { "start": "1970-01-01T00:00:00Z", "end": "1970-01-01T00:00:20Z" },
              "environments": [ { "id": "test", "assets": [ { "id": "test-cluster" } ] } ]
            }
            """;

        given()
            .contentType("application/json").body(body)
            .when().post("/api/impact")
            .then()
            .statusCode(200)
            .body("payload[0].warnings.size()", is(1))
            .body("payload[0].warnings[0]", startsWith("The measured power is not used"))
            .body("payload[0].serviceImpacts[0].power", nullValue());
    }

    /* Next to the impact's own fields, which keep their paths: what the evaluation was made from */
    @Test
    void getImpact_servesTheActivityEachImpactWasEvaluatedFrom()
    {
        String body = """
            {
              "sourceTimeRange": { "start": "1970-01-01T00:00:00Z", "end": "1970-01-01T00:00:10Z" },
              "environments": [ { "id": "test" } ]
            }
            """;

        given()
            .contentType("application/json").body(body)
            .when().post("/api/impact")
            .then()
            .statusCode(200)
            .body("payload.find { it.assetIdentity.id == 'test-cluster' }.activity.cpuUsage.type", is("nanocores"))
            .body("payload.find { it.assetIdentity.id == 'test-cluster' }.activity.cpuUsage.nanocores", is(400.0f))
            .body("payload.find { it.assetIdentity.id == 'test-cluster' }.activity.containerShares.api", is(0.25f))
            .body("payload.find { it.assetIdentity.id == 'test-cluster' }.activity.range.start", is("1970-01-01T00:00:00Z"))
            .body("payload.find { it.assetIdentity.id == 'test-llm' }.activity.services", notNullValue());
    }

    @Test
    void getImpact_withoutAssetIds_defaultsToAllConfiguredAssets()
    {
        String body = """
            {
              "sourceTimeRange": { "start": "1970-01-01T00:00:00Z", "end": "1970-01-01T00:00:10Z" }
            }
            """;

        given()
            .contentType("application/json").body(body)
            .when().post("/api/impact")
            .then()
            .statusCode(200)
            .body("payload.size()", is(2))
            .body("payload.assetIdentity.id", containsInAnyOrder("test-cluster", "test-llm"));
    }

    @Test
    void getImpact_withEnvironmentId_returnsAllAssetsOfThatEnvironment()
    {
        String body = """
            {
              "sourceTimeRange": { "start": "1970-01-01T00:00:00Z", "end": "1970-01-01T00:00:10Z" },
              "environments": [ { "id": "test" } ]
            }
            """;

        given()
            .contentType("application/json").body(body)
            .when().post("/api/impact")
            .then()
            .statusCode(200)
            .body("payload.size()", is(2))
            .body("payload.assetIdentity.environmentId", containsInAnyOrder("test", "test"))
            .body("payload.find { it.assetIdentity.id == 'test-cluster' }.provider", is("BOAVIZTA"))
            .body("payload.find { it.assetIdentity.id == 'test-cluster' }.footprint.gwp", notNullValue())
            .body("payload.find { it.assetIdentity.id == 'test-cluster' }.serviceImpacts[0].assetType.name", is("tech.illuin.wombat-module.kubernetes-api"))
            .body("payload.find { it.assetIdentity.id == 'test-cluster' }.serviceImpacts[0].location.namespace", is("test-ns"));
    }

    @Test
    void getImpact_serializesKubernetesAndLlmSpecificFields()
    {
        String body = """
            {
              "sourceTimeRange": { "start": "1970-01-01T00:00:00Z", "end": "1970-01-02T00:00:00Z" },
              "environments": [ { "id": "test" } ]
            }
            """;

        given()
            .contentType("application/json").body(body)
            .when().post("/api/impact")
            .then()
            .statusCode(200)
            .body("payload.find { it.assetIdentity.id == 'test-cluster' }.serviceImpacts[0].profile", notNullValue())
            .body("payload.find { it.assetIdentity.id == 'test-cluster' }.serviceImpacts[0].profile.instanceType", is("wombat:c5.large"))
            .body("payload.find { it.assetIdentity.id == 'test-cluster' }.serviceImpacts[0].serverSpecification", notNullValue())
            .body("payload.find { it.assetIdentity.id == 'test-cluster' }.serviceImpacts[0].location.namespace", is("test-ns"))
            .body("payload.find { it.assetIdentity.id == 'test-cluster' }.serviceImpacts[0].footprint.energy.use.value", notNullValue())
            .body("payload.find { it.assetIdentity.id == 'test-llm' }.serviceImpacts[0].footprint.energy.use.value", notNullValue())
            .body("payload.find { it.assetIdentity.id == 'test-llm' }.serviceImpacts[0]", not(hasKey("estimation")))
            .body("payload.find { it.assetIdentity.id == 'test-llm' }.serviceImpacts[0].requestCount", notNullValue())
            .body("payload.find { it.assetIdentity.id == 'test-llm' }.serviceImpacts[0].tokens.OUTPUT", notNullValue());
    }

    @Test
    void getImpact_filtersServicesFromCamelCaseRequest()
    {
        String body = """
            {
              "sourceTimeRange": { "start": "1970-01-01T00:00:00Z", "end": "1970-01-01T00:00:10Z" },
              "environments": [ { "id": "test", "assets": [ { "id": "test-cluster", "serviceIds": ["api"] } ] } ]
            }
            """;

        given()
            .contentType("application/json").body(body)
            .when().post("/api/impact")
            .then()
            .statusCode(200)
            .body("payload.size()", is(1))
            .body("payload[0].serviceImpacts.size()", is(1))
            .body("payload[0].serviceImpacts[0].serviceId", is("api"));
    }

    @Test
    void getTimeline_rescalesAndReturnsSeriesBuckets()
    {
        String body = """
            {
              "sourceTimeRange": { "start": "1970-01-01T00:00:00Z", "end": "1970-01-09T00:00:00Z" },
              "environments": [ { "id": "test" } ]
            }
            """;

        given()
            .contentType("application/json").body(body)
            .when().post("/api/impact/timeline")
            .then()
            .statusCode(200)
            .body("payload.stepMs", is(86_400_000))
            .body("payload.stepLabel", is("daily"))
            .body("payload.stepPlural", is("days"))
            .body("payload.bucketStarts.size()", is(8))
            .body("payload.series.size()", is(3))
            .body("payload.series.key", containsInAnyOrder("gwp", "pe", "adp"))
            .body("payload.series[0].buckets.size()", is(8));
    }

    @Test
    void getTimeline_serviceIdsChangeTheReturnedBuckets()
    {
        String allServices = """
            {
              "sourceTimeRange": { "start": "1970-01-01T00:00:00Z", "end": "1970-01-09T00:00:00Z" },
              "environments": [ { "id": "test", "assets": [ { "id": "test-cluster" } ] } ]
            }
            """;
        String oneService = """
            {
              "sourceTimeRange": { "start": "1970-01-01T00:00:00Z", "end": "1970-01-09T00:00:00Z" },
              "environments": [ { "id": "test", "assets": [ { "id": "test-cluster", "serviceIds": ["api"] } ] } ]
            }
            """;

        List<?> allBuckets = given()
            .contentType("application/json").body(allServices)
            .when().post("/api/impact/timeline")
            .then().statusCode(200)
            .extract().path("payload.series.find { it.key == 'gwp' }.buckets");
        List<?> filteredBuckets = given()
            .contentType("application/json").body(oneService)
            .when().post("/api/impact/timeline")
            .then().statusCode(200)
            .extract().path("payload.series.find { it.key == 'gwp' }.buckets");

        assertNotEquals(allBuckets, filteredBuckets);
    }

    @Test
    void getImpact_withoutActivityInRange_returnsBadRequestWithItsReason()
    {
        String body = """
            {
              "sourceTimeRange": { "start": "2000-01-01T00:00:00Z", "end": "2000-01-02T00:00:00Z" },
              "environments": [ { "id": "test", "assets": [ { "id": "test-cluster" } ] } ]
            }
            """;

        given()
            .contentType("application/json").body(body)
            .when().post("/api/impact")
            .then()
            .statusCode(400)
            .body("status.metadata.reason", is(ImpactController.NO_DATA_REASON))
            .body("status.metadata." + ImpactController.FAILURES_KEY, notNullValue());
    }

    @Test
    void getTimeline_withNoMatchingAssets_returnsBadRequest()
    {
        String body = """
            {
              "sourceTimeRange": { "start": "1970-01-01T00:00:00Z", "end": "1970-01-09T00:00:00Z" },
              "environments": [ { "id": "test", "assets": [ { "id": "unknown-asset" } ] } ]
            }
            """;

        given()
            .contentType("application/json").body(body)
            .when().post("/api/impact/timeline")
            .then()
            .statusCode(400);
    }

    @Test
    void getImpact_withUnknownEnvironmentId_returns400()
    {
        String body = """
            {
              "sourceTimeRange": { "start": "1970-01-01T00:00:00Z", "end": "1970-01-01T00:00:10Z" },
              "environments": [ { "id": "unknown-env" } ]
            }
            """;

        given()
            .contentType("application/json").body(body)
            .when().post("/api/impact")
            .then()
            .statusCode(400);
    }

    @Test
    void getImpact_environmentWithoutId_returns400()
    {
        String body = """
            {
              "sourceTimeRange": { "start": "1970-01-01T00:00:00Z", "end": "1970-01-01T00:00:10Z" },
              "environments": [ { "assets": [ { "id": "test-cluster" } ] } ]
            }
            """;

        given()
            .contentType("application/json").body(body)
            .when().post("/api/impact")
            .then()
            .statusCode(400);
    }

    @Test
    void getEnvironments_listsConfiguredEnvironments()
    {
        given()
            .when().get("/api/impact/environments")
            .then()
            .statusCode(200)
            .body("payload.size()", is(1))
            .body("payload[0].id", is("test"))
            .body("payload[0].assets.size()", is(2))
            .body("payload[0].assets.id", containsInAnyOrder("test-cluster", "test-llm"))
            .body("payload[0].time_range", nullValue());
    }

    @Test
    void getAssets_returnsAssetSummariesOfEnvironment()
    {
        given()
            .when().get("/api/impact/environments/test/assets")
            .then()
            .statusCode(200)
            .body("payload.size()", is(2))
            .body("payload.type.name", containsInAnyOrder("tech.illuin.wombat-module.kubernetes-api", "tech.illuin.wombat-module.llm-static"))
            .body("payload.find { it.id == 'test-cluster' }.name", is("test-cluster"));
    }

    @Test
    void getAssets_unknownEnvironment_returns404()
    {
        given()
            .when().get("/api/impact/environments/unknown-env/assets")
            .then()
            .statusCode(404);
    }

    @Transactional
    void emptyDatapoints()
    {
        datapointRepository.deleteAll();
    }
}
