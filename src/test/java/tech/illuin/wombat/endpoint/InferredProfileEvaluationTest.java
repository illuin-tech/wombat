package tech.illuin.wombat.endpoint;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.asset.profile.RecordedProfile;
import tech.illuin.wombat.core.asset.profile.recorded.RecordedCloudServerProfile;
import tech.illuin.wombat.core.asset.profile.recorded.RecordedOrigin;
import tech.illuin.wombat.core.asset.profile.recorded.RecordedServerProfile;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.asset.term.ServerProviderId;
import tech.illuin.wombat.core.source.data.KubernetesData;
import tech.illuin.wombat.engine.connector.boavizta.BoaviztaTestData;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigurationHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.ProfileKind;
import tech.illuin.wombat.engine.context.asset.persistence.AssetRepository;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentRepository;
import tech.illuin.wombat.engine.impact.kubernetes.KubernetesMetricRepository;
import tech.illuin.wombat.module.boavizta.connector.BoaviztaClient;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIModule;
import tech.illuin.wombat.persistence.model.KubernetesMetricEntity;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;

/**
 * A cluster whose profile is left to infer is evaluated, over each period, with the profile recorded as inferred then:
 * the asset has no kubeconfig its profile could be inferred from now, so only the recorded profiles can be used.
 */
@QuarkusTest
class InferredProfileEvaluationTest
{
    private static final String ENVIRONMENT = "inferred-profile-env";
    private static final String ASSET = "inferred-profile-cluster";
    private static final AssetIdentity IDENTITY = AssetIdentity.of(ASSET, ENVIRONMENT, KubernetesAPIModule.TYPE);
    /* The cluster ran on c5.large nodes from T0, then on m5.xlarge ones from T1 */
    private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant T1 = Instant.parse("2026-01-01T12:00:00Z");

    @Inject EnvironmentRepository environments;
    @Inject AssetRepository assets;
    @Inject AssetProfileHistoryRepository profileHistory;
    @Inject AssetConfigurationHistoryRepository configurationHistory;
    @Inject KubernetesMetricRepository metrics;
    @Inject BoaviztaClient boaviztaClient;
    @Inject EntityManager entityManager;

    @BeforeEach
    void setUp()
    {
        this.clean();
        Mockito.reset(this.boaviztaClient);
        Mockito.when(this.boaviztaClient.getInstanceConfig(any(), any())).thenReturn(BoaviztaTestData.fakeInstanceConfig(8));
        Mockito.when(this.boaviztaClient.getInstanceImpact(anyBoolean(), anyInt(), any(), any())).thenReturn(BoaviztaTestData.fakeImpactResponse());

        given().contentType(ContentType.JSON)
            .body(Map.of("id", ENVIRONMENT, "name", "Inferred profiles"))
            .when().post("/api/environments")
            .then().statusCode(201);
        Map<String, Object> asset = AssetControllerTest.createBody(ASSET, ENVIRONMENT, inferringCluster());
        asset.put("type", KubernetesAPIModule.TYPE.name());
        given().contentType(ContentType.JSON)
            .body(asset)
            .when().post("/api/assets")
            .then().statusCode(201);

        /* Declared before T0, so that what was inferred from T0 on is recorded under its declared profile */
        QuarkusTransaction.requiringNew().run(() -> {
            for (String entity : List.of("AssetProfileHistory", "AssetConfigurationHistory"))
            {
                this.entityManager.createQuery("UPDATE " + entity + " SET validFrom = :from WHERE assetId = :id")
                    .setParameter("from", T0.minus(Duration.ofDays(1)))
                    .setParameter("id", ASSET)
                    .executeUpdate();
            }
        });
        AssetProfileHistory declared = this.profileHistory.findOpen(ASSET, ENVIRONMENT, ProfileKind.DECLARED).orElseThrow();
        this.profileHistory.open(AssetProfileHistory.inferred(declared, recorded("c5.large"), T0));
        this.profileHistory.open(AssetProfileHistory.inferred(declared, recorded("m5.xlarge"), T1));

        QuarkusTransaction.requiringNew().run(() -> {
            this.metrics.save(metricRow(T0.plus(Duration.ofHours(1))));
            this.metrics.save(metricRow(T1.plus(Duration.ofHours(1))));
        });
    }

    @AfterEach
    void clean()
    {
        QuarkusTransaction.requiringNew().run(() -> this.metrics.deleteByAssetIds(List.of(ASSET)));
        ContextControllerCleanup.clean(this.environments, this.assets, this.profileHistory, this.configurationHistory, List.of(ENVIRONMENT), List.of(ASSET));
    }

    @Test
    void eachPeriodIsEvaluatedWithTheProfileRecordedAsInferredThen()
    {
        this.assertEvaluatedWith(T0, "wombat:c5.large");
        this.assertEvaluatedWith(T1, "wombat:m5.xlarge");
    }

    private void assertEvaluatedWith(Instant start, String instanceType)
    {
        String body = """
            {
              "sourceTimeRange": { "start": "%s", "end": "%s" },
              "environments": [ { "id": "%s", "assets": [ { "id": "%s" } ] } ]
            }
            """.formatted(start, start.plus(Duration.ofHours(6)), ENVIRONMENT, ASSET);

        given()
            .contentType("application/json").body(body)
            .when().post("/api/impact")
            .then()
            .statusCode(200)
            .body("status.metadata." + ImpactController.FAILURES_KEY + ".size()", is(0))
            .body("payload.size()", is(1))
            .body("payload[0].profileOrigin.name", is("NODES"))
            .body("payload[0].serviceImpacts[0].profile.instanceType", is(instanceType));
    }

    /** The provisioned test-cluster's properties, with its profile left to infer. */
    private static Map<String, Object> inferringCluster()
    {
        Map<String, Object> cluster = new HashMap<>(given().when().get("/api/assets/test-cluster").then().statusCode(200).extract().path("payload"));
        for (String key : List.of("id", "environmentId", "name", "type", "uuid", "owner", "description", "provisioned", "createdAt", "updatedAt", "disabledAt", "deletedAt"))
            cluster.remove(key);
        cluster.put("profile", Map.of("type", "inferred"));
        return cluster;
    }

    /** What the kubernetes-api module records for a cluster of 3 nodes of {@code instanceType}. */
    private static RecordedProfile recorded(String instanceType)
    {
        return RecordedServerProfile.record(new RecordedCloudServerProfile(
            ServerProviderId.of("aws"), CloudInstanceId.of(instanceType), Country.ofCode("FRA").orElseThrow(), Lifetime.ofYears(5), 3,
            new RecordedOrigin("NODES", "Nodes", "Read from the cluster's nodes"), List.of()
        )).orElseThrow();
    }

    private static KubernetesMetricEntity metricRow(Instant at)
    {
        KubernetesMetricEntity row = new KubernetesMetricEntity();
        row.instantMs = at.toEpochMilli();
        row.windowMs = 3_600_000L;
        row.compacted = true;
        row.assign(IDENTITY);
        row.data = new KubernetesData("api", ASSET, "test-ns", "podA", 100.0, 0.0);
        row.cpuNanocores = 100.0;
        return row;
    }
}
