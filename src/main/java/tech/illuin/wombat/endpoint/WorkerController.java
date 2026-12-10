package tech.illuin.wombat.endpoint;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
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
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.source.Monitorable;
import tech.illuin.wombat.endpoint.response.Response;
import tech.illuin.wombat.endpoint.response.Status;
import tech.illuin.wombat.engine.context.EnvironmentReconciler;
import tech.illuin.wombat.engine.context.asset.AssetConflictException;
import tech.illuin.wombat.engine.context.asset.AssetValidator;
import tech.illuin.wombat.engine.context.asset.InferredProfileRecorder;
import tech.illuin.wombat.engine.context.asset.InferredProfileSample;
import tech.illuin.wombat.engine.context.asset.InvalidAssetException;
import tech.illuin.wombat.engine.context.environment.EnvironmentConflictException;
import tech.illuin.wombat.engine.monitor.MonitoredEnvironment;
import tech.illuin.wombat.engine.monitor.MonitoredEnvironments;
import tech.illuin.wombat.feature.Feature;
import tech.illuin.wombat.persistence.backend.push.PushBackendConfig;
import tech.illuin.wombat.security.Permission;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Receives the environments declared by workers, so an aggregator evaluates their assets without declaring them itself,
 * and the profiles they infer for them, which the aggregator cannot infer: it does not reach their environments.
 * Each worker owns the assets it declares, see {@link EnvironmentReconciler}, identified as {@code workerId.assetId}, so
 * two workers declaring the same asset id declare two assets.
 * Served with the {@link Feature#API_WRITE}, by an aggregator by default.
 */
@Path("api/workers")
@EndpointDisabled(name = Feature.Keys.API_WRITE, stringValue = "false")
public class WorkerController
{
    private final EnvironmentReconciler reconciler;
    private final AssetValidator validator;
    private final JsonMapper assetMapper;
    private final InferredProfileRecorder profiles;

    public WorkerController(
        EnvironmentReconciler reconciler,
        AssetValidator validator,
        JsonMapper assetMapper,
        InferredProfileRecorder profiles
    ) {
        this.reconciler = reconciler;
        this.validator = validator;
        this.assetMapper = assetMapper;
        this.profiles = profiles;
    }

    /**
     * Replaces the environments declared by a worker: its assets missing from the request are deleted. The environments are
     * shared with the other workers and the aggregator, the assets are not.
     */
    @PUT
    @Path("/{worker}/environments")
    @PermissionsAllowed(Permission.Names.API_ENVIRONMENT_WRITE)
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(
        responseCode = "200",
        content = @Content(
            mediaType = MediaType.APPLICATION_JSON,
            schema = @Schema(
                properties = {
                    @SchemaProperty(name = "status", implementation = Status.class),
                    @SchemaProperty(name = "payload", implementation = EnvironmentReconciler.Result.class)
                }
            )
        )
    )
    @APIResponse(responseCode = "409", description = "An asset is already declared by the aggregator, under the same workerId.assetId")
    public Response<EnvironmentReconciler.Result> declare(
        @PathParam("worker") @Pattern(regexp = PushBackendConfig.WORKER_ID_PATTERN) String worker,
        @NotNull @Valid MonitoredEnvironments environments
    ) {
        for (Asset asset : environments.allAssets())
            this.validate(asset);

        try {
            return Response.success(this.reconciler.reconcile(worker, this.qualify(worker, environments)));
        }
        catch (EnvironmentConflictException | AssetConflictException e) {
            throw new ClientErrorException(e.getMessage(), jakarta.ws.rs.core.Response.Status.CONFLICT);
        }
    }

    /**
     * Records the profiles a worker inferred for its assets, those that changed since the last ones, from when the worker
     * inferred them (see {@link InferredProfileRecorder#store}). The profile of an asset the worker has not declared (yet)
     * is skipped and reported in the response status, under {@code errors}, with the asset id the worker knows.
     */
    @POST
    @Path("/{worker}/profiles")
    @PermissionsAllowed(Permission.Names.API_ENVIRONMENT_WRITE)
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(
        responseCode = "200",
        content = @Content(
            mediaType = MediaType.APPLICATION_JSON,
            schema = @Schema(
                properties = {
                    @SchemaProperty(name = "status", implementation = Status.class, description = "Lists the skipped profiles under metadata.errors, if any"),
                    @SchemaProperty(name = "payload", implementation = Integer.class, description = "Number of profiles recorded, those that changed")
                }
            )
        )
    )
    public Response<Integer> profiles(
        @PathParam("worker") @Pattern(regexp = PushBackendConfig.WORKER_ID_PATTERN) String worker,
        @NotNull @Valid List<@NotNull @Valid InferredProfileSample> samples
    ) {
        int recorded = 0;
        List<SkippedProfile> skipped = new ArrayList<>();
        for (InferredProfileSample sample : samples)
        {
            String owned = worker + "." + sample.asset().id();
            InferredProfileRecorder.Outcome outcome = this.profiles.store(owned, sample.asset().environmentId(), sample.profile(), sample.observedAt());
            if (outcome == InferredProfileRecorder.Outcome.RECORDED)
                recorded++;
            else if (outcome == InferredProfileRecorder.Outcome.NO_DECLARED_PROFILE)
                skipped.add(new SkippedProfile(sample.asset().id(), "Asset not declared by worker " + worker));
        }

        if (skipped.isEmpty())
            return Response.success(recorded);
        return Response.success("Recorded " + recorded + " profile(s), skipped " + skipped.size(), recorded).set(SkippedProfile.STATUS_KEY, skipped);
    }

    private Map<String, MonitoredEnvironment> qualify(String worker, MonitoredEnvironments environments)
    {
        Map<String, MonitoredEnvironment> qualified = new LinkedHashMap<>();
        environments.environments().forEach((id, environment) -> qualified.put(
            id, new MonitoredEnvironment(environment.id(), environment.workspace(), environment.assets().stream().map(asset -> this.qualify(worker, asset)).toList())
        ));
        return qualified;
    }

    /** Through JSON, since an asset only takes its identity when created. */
    private Asset qualify(String worker, Asset asset)
    {
        ObjectNode node = this.assetMapper.valueToTree(asset);
        node.put("id", worker + "." + asset.identity().id());
        try {
            return this.assetMapper.treeToValue(node, Asset.class);
        }
        catch (JacksonException e) {
            throw new IllegalStateException("Failed to qualify asset " + asset.identity().id() + " of worker " + worker, e);
        }
    }

    /**
     * This instance evaluates the asset, so it needs its module, and a worker only declares what it samples, see
     * {@link AssetValidator}. The asset's secrets are not checked: those of its source are resolved on the worker, and
     * this instance may not know them.
     */
    private void validate(Asset asset)
    {
        try {
            this.validator.validate(asset);
        }
        catch (InvalidAssetException e) {
            throw new BadRequestException(e.getMessage());
        }

        if (!(asset instanceof Monitorable))
            throw new BadRequestException("Asset " + asset.identity().id() + " of type " + asset.type().name() + " is not monitorable, declare it in the aggregator's environments file");
    }

    /**
     * @param assetId the id the worker knows
     */
    public record SkippedProfile(String assetId, String reason)
    {
        public static final String STATUS_KEY = "errors";
    }
}
