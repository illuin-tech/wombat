package tech.illuin.wombat.persistence.backend.push;

import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentEntity;
import tech.illuin.wombat.engine.monitor.WorkerDeclaration;
import tech.illuin.wombat.engine.context.asset.InferredProfileSample;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import feign.Client;
import feign.Feign;
import feign.Request;
import feign.jackson3.Jackson3Decoder;
import feign.jackson3.Jackson3Encoder;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;
import tech.illuin.wombat.commons.NodeMode;
import tech.illuin.wombat.commons.WombatProperties;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Environment;
import tech.illuin.wombat.core.context.VersionHistory;
import tech.illuin.wombat.core.context.WombatContextProvider;
import tech.illuin.wombat.engine.context.environment.EnvironmentService;
import tech.illuin.wombat.engine.monitor.MonitoredEnvironment;
import tech.illuin.wombat.engine.monitor.MonitoredEnvironments;
import tech.illuin.wombat.persistence.backend.api.Action;
import tech.illuin.wombat.persistence.backend.api.PersistenceBackend;
import tech.illuin.wombat.persistence.backend.api.ProcessSupplier;
import tech.illuin.wombat.persistence.backend.api.store.MetricStoreContainer;
import tech.illuin.wombat.security.apikey.ApiKeyAuthenticationMechanism;

import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Backend of the {@link NodeMode#WORKER} mode: sampled metrics are pushed to an aggregator instead of the local
 * database, and the environments they belong to are declared to it.
 */
@ApplicationScoped
public class PushBackendConfig
{
    public static final String BACKEND_PUSH = "push";
    /** No {@code .}, which ends the worker id in the ids of its assets on the aggregator, {@code workerId.assetId}. */
    public static final String WORKER_ID_PATTERN = "[a-z0-9_-]+";
    private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(30);
    private static final String DECLARATION_CRON = "0 * * * * ?";

    @Produces @Singleton
    public PersistenceBackend providePushBackend(
        WombatProperties wombat,
        Instance<ObjectMapper> mapper,
        Instance<JsonMapper> assetMapper,
        Instance<WombatContextProvider> context,
        Instance<EnvironmentService> environmentService,
        Instance<VersionHistory> history
    ) {
        if (wombat.mode() != NodeMode.worker)
            return PersistenceBackend.disabled(BACKEND_PUSH);

        WorkerProperties properties = wombat.worker();
        AggregatorProperties aggregator = properties.aggregator().orElseThrow(() -> new IllegalArgumentException("wombat.worker.aggregator properties must be provided in worker mode"));
        String worker = properties.id().orElseThrow(() -> new IllegalArgumentException("wombat.worker.id must be provided in worker mode"));
        if (!worker.matches(WORKER_ID_PATTERN))
            throw new IllegalArgumentException("wombat.worker.id must match " + WORKER_ID_PATTERN + ", got: " + worker);

        Supplier<Action> declaration = () -> new EnvironmentDeclaration(
            createClient(WombatEnvironmentClient.class, aggregator, assetMapper.get()),
            worker,
            () -> new WorkerDeclaration(declaration(context.get(), environmentService.get()).environments(), samples(context.get(), history.get(), assetMapper.get()))
        );
        return PersistenceBackend.of(
            BACKEND_PUSH,
            /* Not declared at the backend setup: the database is only filled from the file afterwards */
            List.of(),
            List.of(new ProcessSupplier("environment-declaration", DECLARATION_CRON, declaration)),
            /* Quarkus' mapper, a JsonMapper since Quarkus 4: injecting JsonMapper would resolve to the asset one */
            stores(aggregator, worker, (JsonMapper) mapper.get())
        );
    }

    /**
     * What the worker samples, read again at every run: the environments of its file and those created through its API,
     * in their workspaces. One made before the assets are created again after a restart (the database being in memory)
     * is fixed by the next.
     */
    private static MonitoredEnvironments declaration(WombatContextProvider context, EnvironmentService environmentService)
    {
        Map<String, String> workspaces = environmentService.activeWorkspaces();
        Map<String, MonitoredEnvironment> environments = new LinkedHashMap<>();
        for (Environment environment : context.provide().environments())
            environments.put(environment.id(), new MonitoredEnvironment(environment.id(), workspaces.get(environment.id()), environment.assets()));
        return new MonitoredEnvironments(environments);
    }

    /**
     * The last profile resolved for each asset whose history tells one: on a worker, the one its monitor last submitted.
     */
    private static List<InferredProfileSample> samples(WombatContextProvider context, VersionHistory history, JsonMapper mapper)
    {
        Instant now = EnvironmentEntity.now();
        TimeRange at = TimeRange.between(now, now);
        return context.provide().assets().stream()
            .flatMap(asset -> history.inferred(asset, at).latest().map(resolved -> InferredProfileSample.of(asset, resolved, now, mapper)).stream())
            .toList();
    }

    public static MetricStoreContainer stores(AggregatorProperties properties, String worker, JsonMapper mapper)
    {
        WombatPushClient client = createClient(WombatPushClient.class, properties, mapper);
        return new MetricStoreContainer(Map.of(
            ServiceFamily.KUBERNETES_CONTAINER, new PushMetricStore<>(client, worker, mapper),
            ServiceFamily.LLM, new PushMetricStore<>(client, worker, mapper)
        ));
    }

    public static <T> T createClient(Class<T> type, AggregatorProperties properties, JsonMapper mapper)
    {
        Duration timeout = properties.timeout().orElse(DEFAULT_TIMEOUT);
        Feign.Builder builder = Feign.builder()
            .encoder(new Jackson3Encoder(mapper))
            .decoder(new Jackson3Decoder(mapper))
            .requestInterceptor(template -> template.header(ApiKeyAuthenticationMechanism.HEADER, properties.apiKey()))
            .options(new Request.Options(timeout, timeout, true));

        properties.proxyUrl().ifPresent(proxyUrl -> {
            if (proxyUrl.isBlank())
                return;
            URI proxy = URI.create(proxyUrl);
            if (proxy.getHost() == null || proxy.getPort() == -1)
                throw new IllegalArgumentException("wombat.worker.aggregator.proxy-url must include a host and port, got: " + proxyUrl);
            builder.client(new Client.Proxied(null, null, new Proxy(Proxy.Type.HTTP, new InetSocketAddress(proxy.getHost(), proxy.getPort()))));
        });

        return builder.target(type, properties.url().replaceAll("/+$", ""));
    }
}
