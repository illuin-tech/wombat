package tech.illuin.wombat.endpoint;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.resteasy.reactive.server.EndpointDisabled;
import io.quarkus.security.PermissionsAllowed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.media.SchemaProperty;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.source.data.MetricData;
import tech.illuin.wombat.endpoint.response.Response;
import tech.illuin.wombat.endpoint.response.Status;
import tech.illuin.wombat.engine.module.registry.ModuleMetadata;
import tech.illuin.wombat.engine.module.registry.ModuleRegistry;
import tech.illuin.wombat.engine.worker.WorkerRegistry;
import tech.illuin.wombat.feature.Feature;
import tech.illuin.wombat.persistence.backend.push.PushBackendConfig;
import tech.illuin.wombat.persistence.backend.api.store.MetricSample;
import tech.illuin.wombat.persistence.backend.api.store.MetricStoreContainer;
import tech.illuin.wombat.persistence.backend.api.store.SkippedMetrics;
import tech.illuin.wombat.security.Permission;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Receives metrics sampled by workers, see {@link tech.illuin.wombat.persistence.backend.push.PushBackendConfig}. Served
 * with the {@link Feature#API_WRITE}, by an aggregator by default. Each worker already aggregated its metrics over its sampling window, so they
 * are saved to the database as they are, at the start of the worker's window, for the asset {@code workerId.assetId}, see
 * {@link WorkerController}. A sample for an asset type without an active module, or of a service family without a store,
 * is skipped and reported in the response status, under {@code errors}, with the asset id the worker knows; the others
 * are saved. What became of each is recorded in the {@link WorkerRegistry}.
 */
@Path("api/workers/{worker}/metrics")
@EndpointDisabled(name = Feature.Keys.API_WRITE, stringValue = "false")
@PermissionsAllowed(Permission.Names.API_METRIC_WRITE)
public class MetricController
{
    private final MetricStoreContainer stores;
    private final ModuleRegistry modules;
    private final WorkerRegistry workers;

    private static final String SAVE_FAILED = "The aggregator failed to save them: its logs tell why";
    private static final Logger logger = LoggerFactory.getLogger(MetricController.class);

    public MetricController(
        MetricStoreContainer stores,
        ModuleRegistry modules,
        WorkerRegistry workers
    ) {
        this.stores = stores;
        this.modules = modules;
        this.workers = workers;
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(
        responseCode = "200",
        content = @Content(
            mediaType = MediaType.APPLICATION_JSON,
            schema = @Schema(
                properties = {
                    @SchemaProperty(name = "status", implementation = Status.class, description = "Lists the skipped metrics under metadata.errors, if any"),
                    @SchemaProperty(name = "payload", implementation = Integer.class, description = "Number of saved metrics")
                }
            )
        )
    )
    public Response<Integer> push(
        @PathParam("worker") @Pattern(regexp = PushBackendConfig.WORKER_ID_PATTERN) String worker,
        @NotNull @Valid List<@NotNull @Valid MetricSample<MetricData>> samples
    ) {
        List<Received> received = samples.stream().map(sample -> new Received(sample, this.refusal(sample))).toList();
        List<MetricSample<MetricData>> accepted = received.stream()
            .filter(metric -> metric.refusal() == null)
            .map(metric -> owned(worker, metric.sample()))
            .toList();
        this.save(worker, accepted, received);
        /* Once committed: a commit that fails saves nothing */
        this.workers.pushed(worker, received.stream().map(metric -> metric.pushed(null)).toList());

        List<SkippedMetrics> errors = skipped(received);
        if (errors.isEmpty())
            return Response.success(accepted.size());

        errors.forEach(error -> logger.trace("Skipped {} metric(s) pushed for asset {}: {}", error.count(), error.assetId(), error.reason()));
        return Response.success("Saved " + accepted.size() + " metric(s), skipped " + (samples.size() - accepted.size()), accepted.size()).set(SkippedMetrics.STATUS_KEY, errors);
    }

    /** Whatever the failure, the metrics are lost: the worker does not push them again. */
    @SuppressWarnings("checkstyle:IllegalCatch")
    private void save(String worker, List<MetricSample<MetricData>> accepted, List<Received> received)
    {
        try {
            QuarkusTransaction.requiringNew().run(() -> this.stores.save(accepted));
        }
        catch (RuntimeException e) {
            this.workers.pushFailed(worker, received.stream().map(metric -> metric.pushed(SAVE_FAILED)).toList());
            throw e;
        }
    }

    /** Why a sample is skipped, {@code null} when it is accepted. */
    private String refusal(MetricSample<MetricData> sample)
    {
        if (!this.hasActiveModule(sample.asset()))
            return "No active module for asset type " + sample.asset().assetType();
        if (!this.stores.supports(sample.data().serviceFamily()))
            return "No store for service family " + sample.data().serviceFamily();
        return null;
    }

    private static MetricSample<MetricData> owned(String worker, MetricSample<MetricData> sample)
    {
        AssetIdentity asset = sample.asset();
        return new MetricSample<>(new AssetIdentity(worker + "." + asset.id(), asset.environmentId(), asset.assetType()), sample.window(), sample.data());
    }

    private static List<SkippedMetrics> skipped(List<Received> received)
    {
        Map<SkipKey, Integer> counts = received.stream()
            .filter(metric -> metric.refusal() != null)
            .collect(Collectors.toMap(metric -> new SkipKey(metric.sample().asset(), metric.refusal()), metric -> 1, Integer::sum, LinkedHashMap::new));
        return counts.entrySet().stream()
            .map(entry -> new SkippedMetrics(entry.getKey().asset().id(), entry.getKey().asset().assetType(), entry.getKey().reason(), entry.getValue()))
            .toList();
    }

    private boolean hasActiveModule(AssetIdentity asset)
    {
        return this.modules.getModule(asset.assetType())
            .filter(ModuleMetadata::active)
            .isPresent();
    }

    private record SkipKey(AssetIdentity asset, String reason) {}

    /** @param refusal why it is skipped, {@code null} when it is accepted */
    private record Received(MetricSample<MetricData> sample, String refusal)
    {
        /** @param failure why the accepted ones were not saved, {@code null} when they were */
        WorkerRegistry.PushedMetric pushed(String failure)
        {
            return new WorkerRegistry.PushedMetric(this.sample.asset(), this.sample.window().start(), this.refusal == null ? failure : this.refusal);
        }
    }
}
