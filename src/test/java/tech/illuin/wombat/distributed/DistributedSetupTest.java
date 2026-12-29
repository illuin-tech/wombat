package tech.illuin.wombat.distributed;

import tech.illuin.wombat.engine.monitor.WorkerDeclaration;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import feign.FeignException;
import io.micrometer.core.instrument.MockClock;
import io.micrometer.core.instrument.step.StepRegistryConfig;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import jakarta.inject.Inject;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.engine.context.asset.persistence.AssetEntity;
import tech.illuin.wombat.engine.context.asset.persistence.AssetRepository;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentRepository;
import tech.illuin.wombat.engine.workspace.persistence.WorkspaceRepository;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusModule;
import tech.illuin.wombat.module.llm_anthropic.LLMAnthropicModule;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIModule;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.core.asset.term.ServerProviderId;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.source.data.KubernetesData;
import tech.illuin.wombat.core.source.data.LLMData;
import tech.illuin.wombat.core.source.data.MetricData;
import tech.illuin.wombat.core.source.persistence.WombatMetricPersister;
import tech.illuin.wombat.core.source.Period;
import tech.illuin.wombat.core.source.persistence.micrometer.MicrometerMetricPersister;
import tech.illuin.wombat.engine.impact.kubernetes.KubernetesMetricRepository;
import tech.illuin.wombat.engine.impact.llm.LLMModelMetricRepository;
import tech.illuin.wombat.engine.monitor.DeclaredWorkspace;
import tech.illuin.wombat.engine.monitor.MonitoredEnvironment;
import tech.illuin.wombat.engine.monitor.MonitoredEnvironments;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPISettings;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPICloudProfile;
import tech.illuin.wombat.module.llm_anthropic.LLMAnthropicSettings;
import tech.illuin.wombat.module.llm_anthropic.LLMAnthropicProfile;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusSettings;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusProfile;
import tech.illuin.wombat.persistence.backend.push.AggregatorProperties;
import tech.illuin.wombat.persistence.backend.push.PushBackendConfig;
import tech.illuin.wombat.persistence.backend.push.WombatEnvironmentClient;
import tech.illuin.wombat.persistence.backend.push.WombatWorkerClient;
import tech.illuin.wombat.engine.worker.WorkerHealth;
import tech.illuin.wombat.engine.worker.WorkerInfo;
import tech.illuin.wombat.engine.worker.WorkerRegistry;
import tech.illuin.wombat.engine.worker.WorkerStatus;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.persistence.micrometer.MetricsConfig;
import tech.illuin.wombat.persistence.model.KubernetesMetricEntity;
import tech.illuin.wombat.persistence.model.LLMMetricEntity;
import tech.illuin.wombat.persistence.micrometer.WombatStepMeterRegistry;
import tech.illuin.wombat.security.Caller;
import tech.illuin.wombat.security.Permission;
import tech.illuin.wombat.security.PermissionAugmentor;
import tech.illuin.wombat.security.Role;
import tech.illuin.wombat.security.apikey.ApiKeyService;
import tech.illuin.wombat.ui.AuthenticationEnabledTest;

import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;

/**
 * An aggregator (this application, with authentication on) and two workers sampling separate environments.
 * <p>
 * The workers are the worker-mode pipeline built in-process: the persister sources write to, the step registry
 * aggregating their samples, the push stores sending each closed window to the aggregator with an API key, and the
 * client declaring their environments. Each
 * worker has its own clock, so the test closes their windows instead of waiting 5 minutes. On the aggregator, the test
 * checks the rows it saved, at the instant of each worker's window.
 */
@QuarkusTest
@TestProfile(DistributedSetupTest.AggregatorProfile.class)
class DistributedSetupTest
{
    private static final String KUBERNETES_TYPE = "tech.illuin.wombat-module.kubernetes-api";
    private static final String LLM_TYPE = "tech.illuin.wombat-module.llm-static";
    private static final Country FRANCE = Country.ofCode("FRA").orElseThrow();

    @TestHTTPResource("/")
    URL url;

    @Inject
    ObjectMapper mapper;

    /* What a worker declares its environments with: it knows the asset types from its creation. */
    @Inject
    JsonMapper assetMapper;

    @Inject
    AssetRepository assets;

    @Inject
    EnvironmentRepository environments;

    @Inject
    WorkspaceRepository workspaces;

    @Inject
    ApiKeyService keys;

    @Inject
    List<WombatModule> modules;

    @Inject
    KubernetesMetricRepository kubernetesMetrics;

    @Inject
    LLMModelMetricRepository llmMetrics;

    @Inject
    WorkerRegistry workerRegistry;

    private Worker east;
    private Worker west;

    @BeforeEach
    void setUp()
    {
        String apiKey = this.issueWorkerKey();
        this.east = new Worker("east", this.aggregator(apiKey));
        this.west = new Worker("west", this.aggregator(apiKey));
    }

    @AfterEach
    void tearDown()
    {
        this.east.close();
        this.west.close();
    }

    /* Both workers sample assets with the same ids: the aggregator keeps them apart. */
    @Test
    void workers_pushTheirWindowsToTheAggregator_whichSavesThemAtTheWorkersInstant() throws Exception
    {
        AssetIdentity eastCluster = AssetIdentity.of("cluster", "east", KUBERNETES_TYPE);
        AssetIdentity eastLlm = AssetIdentity.of("llm", "east", LLM_TYPE);
        AssetIdentity westCluster = AssetIdentity.of("cluster", "west", KUBERNETES_TYPE);
        AssetIdentity westLlm = AssetIdentity.of("llm", "west", LLM_TYPE);
        List<String> assetIds = List.of("east.cluster", "east.llm", "west.cluster", "west.llm");
        QuarkusTransaction.requiringNew().run(() -> {
            this.kubernetesMetrics.deleteByAssetIds(assetIds);
            this.llmMetrics.deleteByAssetIds(assetIds);
        });

        /* Several source heartbeats within one window on each worker. */
        this.east.sample(eastCluster, this.type(KUBERNETES_TYPE), pod("api", 100.0, 1024.0));
        this.east.sample(eastCluster, this.type(KUBERNETES_TYPE), pod("api", 300.0, 1024.0));
        this.east.sample(eastLlm, this.type(LLM_TYPE), tokens(50L));
        this.west.sample(westCluster, this.type(KUBERNETES_TYPE), pod("api", 500.0, 2048.0));
        this.west.sample(westLlm, this.type(LLM_TYPE), tokens(70L));
        this.west.sample(westLlm, this.type(LLM_TYPE), tokens(30L));

        long eastWindow = this.east.closeWindow();
        long westWindow = this.west.closeWindow();

        /*
         * One row per asset, saved as soon as it is pushed: what each worker aggregated over its window, the mean CPU/RAM
         * and the summed tokens, at the start of that window on the worker's clock.
         */
        this.assertSaved(owned("east", eastCluster), KUBERNETES_TYPE, eastWindow, 200.0, 1024.0);
        this.assertSaved(owned("west", westCluster), KUBERNETES_TYPE, westWindow, 500.0, 2048.0);
        this.assertSaved(owned("east", eastLlm), LLM_TYPE, eastWindow, 50L);
        this.assertSaved(owned("west", westLlm), LLM_TYPE, westWindow, 100L);
    }

    @Test
    void workers_declareTheirEnvironments_whichTheAggregatorEvaluatesAsTheirs()
    {
        this.east.declare(environment("east", cluster("east", "declared")));
        this.west.declare(environment("west", cluster("west", "declared")));

        assertEquals("east", this.asset("east.declared").owner);
        assertEquals("east", this.asset("east.declared").environmentId);
        assertEquals("east.declared", this.asset("east.declared").properties.identity().id());
        assertEquals("west", this.asset("west.declared").owner);
        assertNull(this.asset("declared"));
        assertNull(this.environments.findById("east").deletedAt);
        assertNull(this.environments.findById("west").deletedAt);
    }

    /*
     * With its API key: a module only active on the worker is told apart, its metrics would be skipped, and an asset not
     * sampled yet is given the time to be.
     */
    @Test
    void worker_reportsWhatItRuns_whichTheAggregatorListsAlongItsDeclaration()
    {
        WorkerInfo info = new WorkerInfo(
            "1.2.3", "east-pod", Instant.parse("2026-01-01T00:00:00Z"), "10s", "monitored/monitored-environments.yaml", true,
            List.of(new WorkerInfo.Module(KUBERNETES_TYPE, true), new WorkerInfo.Module("acme.unknown-module", true)),
            List.of(new WorkerInfo.Sampling("east", "reported", KUBERNETES_TYPE, 10, null, null))
        );
        PushBackendConfig.createClient(WombatWorkerClient.class, this.aggregator(this.issueWorkerKey()), (JsonMapper) this.mapper).report("east", info);
        this.east.declare(environment("east", cluster("east", "reported")));

        WorkerStatus east = this.workerRegistry.list(type -> type.equals(KUBERNETES_TYPE)).stream()
            .filter(worker -> worker.id().equals("east"))
            .findFirst().orElseThrow();
        assertEquals("1.2.3", east.info().version());
        assertEquals("east-pod", east.info().instance());
        assertEquals("10s", east.info().heartbeat());
        assertEquals(List.of(new WorkerStatus.Module(KUBERNETES_TYPE, true, true), new WorkerStatus.Module("acme.unknown-module", true, false)), east.info().modules());
        assertEquals(List.of(new WorkerStatus.DeclaredEnvironment("east", null)), east.declaration().environments());
        assertEquals(Map.of(ServiceFamily.KUBERNETES_CONTAINER, 1), east.declaration().families());
        assertEquals(List.of(new WorkerStatus.Sampling("east", "reported", KUBERNETES_TYPE, 10, null, null, false)), east.info().sampling());
        assertEquals(WorkerHealth.HEALTHY, east.health());
    }

    /* They tell the environments and assets of every workspace, which a user or a member of one does not read. */
    @Test
    @TestSecurity(user = "someone", roles = "wombat-users", augmentors = PermissionAugmentor.class)
    void workers_areNotListedToAUser()
    {
        given().when().get("/api/workers").then().statusCode(403);
        given().when().get("/workers").then().statusCode(403);
        given().when().get("/api/modules").then().statusCode(200);
    }

    @Test
    @TestSecurity(user = "boss", roles = "wombat-admins", augmentors = PermissionAugmentor.class)
    void workers_areListedToAnAdmin()
    {
        given().when().get("/api/workers").then().statusCode(200);
        given().when().get("/workers").then().statusCode(not(anyOf(is(401), is(403))));
    }

    @Test
    void workers_areListedToAKeyHoldingTheirPermissionOnly()
    {
        given().header("X-API-Key", this.issueKey(Permission.Names.API_WORKER_READ)).when().get("/api/workers").then().statusCode(200);
        given().header("X-API-Key", this.issueWorkerKey()).when().get("/api/workers").then().statusCode(403);
    }

    @Test
    void worker_removesAnAssetByNoLongerDeclaringIt()
    {
        this.east.declare(environment("east", cluster("east", "kept"), cluster("east", "removed")));
        this.east.declare(environment("east", cluster("east", "kept")));

        assertNull(this.asset("east.kept").deletedAt);
        assertNotNull(this.asset("east.removed").deletedAt);
    }

    /* test-cluster comes from the aggregator's own environments file. */
    @Test
    void worker_declaresAnAssetIdOfTheAggregator_asItsOwnAsset()
    {
        this.east.declare(environment("test", cluster("test", "test-cluster")));

        assertEquals("east", this.asset("east.test-cluster").owner);
        assertNull(this.asset("test-cluster").owner);
    }

    @Test
    void workers_declaringTheSameAssetId_declareTwoAssets()
    {
        this.east.declare(environment("shared", cluster("shared", "shared-cluster")));
        this.west.declare(environment("shared", cluster("shared", "shared-cluster")));

        assertEquals("east", this.asset("east.shared-cluster").owner);
        assertEquals("west", this.asset("west.shared-cluster").owner);
        assertNull(this.asset("east.shared-cluster").deletedAt);
    }

    /* Anthropic has no source, so nothing for a worker to sample: it is declared in the aggregator's environments file. */
    @Test
    void worker_cannotDeclareAnUnsampledAsset()
    {
        MonitoredEnvironments declaration = environment("east", anthropic("east", "east-anthropic", "EAST_ANTHROPIC_ADMIN_KEY"));

        FeignException rejected = assertThrows(FeignException.class, () -> this.east.declare(declaration));

        assertEquals(400, rejected.status());
        assertNull(this.asset("east.east-anthropic"));
    }

    /* The workspace is part of the declaration: the aggregator creates a missing one, and two workers must agree on it. */
    @Test
    void workers_declareTheWorkspaceOfTheirEnvironments()
    {
        this.east.declare(new MonitoredEnvironments(Map.of("fleet", new MonitoredEnvironment("fleet", "fleet-ws", List.of(cluster("fleet", "fleet-cluster"))))));

        assertEquals("fleet-ws", this.environments.findById("fleet").workspaceId);
        assertEquals("fleet-ws", this.workspaces.findById("fleet-ws").name);

        FeignException rejected = assertThrows(FeignException.class, () -> this.west.declare(
            new MonitoredEnvironments(Map.of("fleet", new MonitoredEnvironment("fleet", "other-ws", List.of(cluster("fleet", "fleet-cluster")))))
        ));
        assertEquals(409, rejected.status());
        assertNull(this.workspaces.findById("other-ws"));
    }

    /*
     * The worker names the workspaces it puts its environments in: the aggregator takes the name of one still named after
     * its id, and the description of one without, but keeps what was set on it otherwise.
     */
    @Test
    void workers_nameTheWorkspacesTheyCreate_unlessNamedOnTheAggregator()
    {
        MonitoredEnvironments customer = new MonitoredEnvironments(Map.of(
            "customer-ns", new MonitoredEnvironment("customer-ns", "team-a", List.of(cluster("customer-ns", "customer-cluster")))
        ));
        this.east.declare(customer, Map.of(
            "team-a", new DeclaredWorkspace("acme", "Team A's environments"),
            "team-z", new DeclaredWorkspace("not declared", null)
        ));

        assertEquals("acme", this.workspaces.findById("team-a").name);
        assertEquals("Team A's environments", this.workspaces.findById("team-a").description);
        assertNull(this.workspaces.findById("team-z"));

        QuarkusTransaction.requiringNew().run(() -> this.workspaces.findById("team-a").name = "Acme Corp");
        this.east.declare(customer, Map.of("team-a", new DeclaredWorkspace("globex", "Team A, again")));

        assertEquals("Acme Corp", this.workspaces.findById("team-a").name);
        assertEquals("Team A's environments", this.workspaces.findById("team-a").description);
    }

    @Test
    void worker_cannotDeclareWithAnUppercaseId()
    {
        try (Worker upper = new Worker("East", this.aggregator(this.issueWorkerKey())))
        {
            FeignException rejected = assertThrows(FeignException.class, () -> upper.declare(environment("east", cluster("east", "east-upper"))));

            assertEquals(400, rejected.status());
            assertNull(this.asset("East.east-upper"));
        }
    }

    /* The Prometheus password is used by the source, which runs on the worker: the aggregator never needs it. */
    @Test
    void worker_declaresASampledAssetRequiringASecret_whichTheAggregatorDoesNotHold()
    {
        this.east.declare(environment("east", prometheus("east", "east-llm", "EAST_PROMETHEUS_PASSWORD")));

        assertEquals("east", this.asset("east.east-llm").owner);
    }

    private static AssetIdentity owned(String worker, AssetIdentity asset)
    {
        return AssetIdentity.of(worker + "." + asset.id(), asset.environmentId(), asset.assetType());
    }

    private AssetEntity asset(String id)
    {
        return this.assets.findById(id);
    }

    private static MonitoredEnvironments environment(String id, Asset... assets)
    {
        return new MonitoredEnvironments(Map.of(id, new MonitoredEnvironment(id, null, List.of(assets))));
    }

    private static Asset cluster(String environment, String id)
    {
        return Asset.of(AssetIdentity.of(id, environment, KubernetesAPIModule.TYPE), KubernetesAPIModule.TYPE, new KubernetesAPICloudProfile(ServerProviderId.of("aws"), CloudInstanceId.of("c5.large"), FRANCE, Lifetime.ofYears(5), 1), new KubernetesAPISettings(new SecretKey("kubeconfig-" + environment), Set.of("default"), Optional.empty(), Optional.empty(), Period.ZERO));
    }

    private static Asset anthropic(String environment, String id, String adminKey)
    {
        return Asset.of(AssetIdentity.of(id, environment, LLMAnthropicModule.TYPE), LLMAnthropicModule.TYPE, new LLMAnthropicProfile(FRANCE, 500, List.of(), List.of(), List.of()), new LLMAnthropicSettings(null, null, SecretKey.of(adminKey)));
    }

    private static Asset prometheus(String environment, String id, String passwordKey)
    {
        return Asset.of(AssetIdentity.of(id, environment, LLMPrometheusModule.TYPE), LLMPrometheusModule.TYPE, new LLMPrometheusProfile(ModelProviderId.of("mistralai"), ModelId.of("mistral-large-latest"), FRANCE, new LLMPrometheusProfile.DynamicProfile("q")), new LLMPrometheusSettings("http://prometheus", null, "user", SecretKey.of(passwordKey), Period.ZERO));
    }

    private void assertSaved(AssetIdentity asset, String type, long instantMs, double cpu, double ram)
    {
        List<KubernetesMetricEntity> rows = this.kubernetesMetrics.listByAssetId(asset.id());
        assertEquals(1, rows.size(), asset.id());
        KubernetesMetricEntity row = rows.getFirst();
        assertEquals(asset, row.identity());
        assertEquals(type, row.assetType);
        assertEquals(instantMs, row.instantMs, asset.id());
        assertEquals(MetricsConfig.SAMPLING.toMillis(), row.windowMs, asset.id());
        assertEquals(cpu, row.cpuNanocores, 1e-9, asset.id());
        assertEquals(ram, row.ramBytes, 1e-9, asset.id());
    }

    private void assertSaved(AssetIdentity asset, String type, long instantMs, long outputTokens)
    {
        List<LLMMetricEntity> rows = this.llmMetrics.listByAssetId(asset.id());
        assertEquals(1, rows.size(), asset.id());
        LLMMetricEntity row = rows.getFirst();
        assertEquals(asset, row.identity());
        assertEquals(type, row.assetType);
        assertEquals(instantMs, row.instantMs, asset.id());
        assertEquals(outputTokens, row.outputTokens, asset.id());
    }

    private AssetType type(String name)
    {
        return this.modules.stream().map(WombatModule::type).filter(type -> type.name().equals(name)).map(AssetType.class::cast).findFirst().orElseThrow();
    }

    private String issueWorkerKey()
    {
        return this.issueKey(Permission.Names.API_METRIC_WRITE, Permission.Names.API_ENVIRONMENT_WRITE);
    }

    private String issueKey(String... permissions)
    {
        Caller admin = new Caller("https://idp", UUID.randomUUID().toString(), "admin", "admin@example.com", EnumSet.of(Role.ADMIN), Role.ADMIN.permissions());
        return this.keys.create(admin, "worker", List.of(permissions), Instant.now().plus(Duration.ofDays(1))).token();
    }

    private AggregatorProperties aggregator(String apiKey)
    {
        String base = this.url.toString();
        return new AggregatorProperties()
        {
            @Override
            public String url()
            {
                return base;
            }

            @Override
            public String apiKey()
            {
                return apiKey;
            }

            @Override
            public Optional<String> proxyUrl()
            {
                return Optional.empty();
            }

            @Override
            public Optional<Duration> timeout()
            {
                return Optional.of(Duration.ofSeconds(5));
            }
        };
    }

    private static KubernetesData pod(String container, double cpu, double ram)
    {
        return new KubernetesData(container, "cluster", "namespace", container + "-pod", cpu, ram);
    }

    private static LLMData tokens(long outputTokens)
    {
        return new LLMData("chat", ModelProviderId.of("mistralai"), ModelId.of("mistral-large-latest"), FRANCE, TokenUsage.of(OUTPUT, outputTokens), 1L, Money.NONE);
    }

    /** What a worker-mode instance wires around its sources. */
    private class Worker implements AutoCloseable
    {
        private final String id;
        private final MockClock clock = new MockClock();
        private final WombatStepMeterRegistry registry;
        private final WombatMetricPersister persister;
        private final WombatEnvironmentClient declarations;

        Worker(String id, AggregatorProperties aggregator)
        {
            this.id = id;
            this.declarations = PushBackendConfig.createClient(WombatEnvironmentClient.class, aggregator, DistributedSetupTest.this.assetMapper);
            this.registry = new WombatStepMeterRegistry(manualConfig(), this.clock, PushBackendConfig.stores(aggregator, id, (JsonMapper) DistributedSetupTest.this.mapper));
            this.persister = new MicrometerMetricPersister(this.registry);
        }

        void sample(AssetIdentity asset, AssetType type, MetricData data) throws Exception
        {
            this.persister.persist(asset, type, List.of(data));
        }

        void declare(MonitoredEnvironments environments)
        {
            this.declare(environments, Map.of());
        }

        void declare(MonitoredEnvironments environments, Map<String, DeclaredWorkspace> workspaces)
        {
            this.declarations.declare(this.id, new WorkerDeclaration(environments.environments(), List.of(), workspaces));
        }

        /** @return the start of the window closed, on this worker's clock */
        long closeWindow()
        {
            long windowStartMs = this.clock.wallTime() / MetricsConfig.SAMPLING.toMillis() * MetricsConfig.SAMPLING.toMillis();
            this.clock.add(MetricsConfig.SAMPLING);
            this.registry.flush();
            return windowStartMs;
        }

        @Override
        public void close()
        {
            this.registry.close();
        }

        /** Disabled so the registry never publishes on its own schedule, nor on close. */
        private static StepRegistryConfig manualConfig()
        {
            return new StepRegistryConfig()
            {
                @Override
                public String prefix()
                {
                    return "wombat";
                }

                @Override
                public Duration step()
                {
                    return MetricsConfig.SAMPLING;
                }

                @Override
                public boolean enabled()
                {
                    return false;
                }

                @Override
                public String get(@NonNull String key)
                {
                    return null;
                }
            };
        }
    }

    public static class AggregatorProfile extends AuthenticationEnabledTest.AuthenticationEnabledProfile
    {
        @Override
        public Map<String, String> getConfigOverrides()
        {
            Map<String, String> overrides = new HashMap<>(super.getConfigOverrides());
            overrides.put("wombat.mode", "aggregator");
            overrides.put("wombat.secret.write-mode", "database");
            overrides.put("wombat.secret.database.active-kek-id", "test");
            overrides.put("wombat.secret.database.kek.test", Base64.getEncoder().encodeToString(
                "01234567890123456789012345678901".getBytes(StandardCharsets.UTF_8)
            ));
            return overrides;
        }
    }
}
