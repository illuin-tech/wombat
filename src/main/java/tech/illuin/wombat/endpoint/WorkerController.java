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
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.media.SchemaProperty;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.asset.profile.ResolvedProfile;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.source.Monitorable;
import tech.illuin.wombat.endpoint.response.Response;
import tech.illuin.wombat.endpoint.response.Status;
import tech.illuin.wombat.engine.context.EnvironmentReconciler;
import tech.illuin.wombat.engine.context.asset.AssetConflictException;
import tech.illuin.wombat.engine.context.asset.AssetValidator;
import tech.illuin.wombat.engine.context.asset.InferredProfileSample;
import tech.illuin.wombat.engine.context.asset.InvalidAssetException;
import tech.illuin.wombat.engine.context.asset.RecordedVersionHistory;
import tech.illuin.wombat.engine.context.environment.EnvironmentConflictException;
import tech.illuin.wombat.engine.monitor.DeclaredWorkspace;
import tech.illuin.wombat.engine.monitor.MonitoredEnvironment;
import tech.illuin.wombat.engine.monitor.MonitoredEnvironments;
import tech.illuin.wombat.engine.monitor.WorkerDeclaration;
import tech.illuin.wombat.engine.module.registry.ModuleMetadata;
import tech.illuin.wombat.engine.module.registry.ModuleRegistry;
import tech.illuin.wombat.engine.worker.WorkerInfo;
import tech.illuin.wombat.engine.worker.WorkerRegistry;
import tech.illuin.wombat.engine.worker.WorkerStatus;
import tech.illuin.wombat.engine.workspace.WorkspaceService;
import tech.illuin.wombat.feature.Feature;
import tech.illuin.wombat.persistence.backend.push.PushBackendConfig;
import tech.illuin.wombat.security.Permission;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Receives the environments declared by workers, so an aggregator evaluates their assets without declaring them itself,
 * and the profiles they infer for them, which the aggregator cannot infer: it does not reach their environments.
 * Each worker owns the assets it declares, see {@link EnvironmentReconciler}, identified as {@code workerId.assetId}, so
 * two workers declaring the same asset id declare two assets. Their declarations and pushes are recorded in the
 * {@link WorkerRegistry}, with what they tell of themselves, and listed on {@code GET api/workers}.
 * Served with the {@link Feature#API_WRITE}, by an aggregator by default.
 */
@Path("api/workers")
@EndpointDisabled(name = Feature.Keys.API_WRITE, stringValue = "false")
public class WorkerController
{
    private final EnvironmentReconciler reconciler;
    private final AssetValidator validator;
    private final JsonMapper assetMapper;
    private final RecordedVersionHistory history;
    private final WorkerRegistry registry;
    private final ModuleRegistry modules;
    private final WorkspaceService workspaces;

    private static final Logger logger = LoggerFactory.getLogger(WorkerController.class);

    public WorkerController(
        EnvironmentReconciler reconciler,
        AssetValidator validator,
        JsonMapper assetMapper,
        RecordedVersionHistory history,
        WorkerRegistry registry,
        ModuleRegistry modules,
        WorkspaceService workspaces
    ) {
        this.reconciler = reconciler;
        this.validator = validator;
        this.assetMapper = assetMapper;
        this.history = history;
        this.registry = registry;
        this.modules = modules;
        this.workspaces = workspaces;
    }

    /**
     * The workers which called this instance since it started, by id, with how they fare: kept in memory, so after a
     * restart a worker only shows up again at its next declaration, every minute. For admins: it tells the environments
     * and assets of every workspace.
     */
    @GET
    @PermissionsAllowed(Permission.Names.API_WORKER_READ)
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(
        responseCode = "200",
        content = @Content(
            mediaType = MediaType.APPLICATION_JSON,
            schema = @Schema(
                properties = {
                    @SchemaProperty(name = "status", implementation = Status.class),
                    @SchemaProperty(name = "payload", type = SchemaType.ARRAY, implementation = WorkerStatus.class)
                }
            )
        )
    )
    public Response<List<WorkerStatus>> list()
    {
        return Response.success(this.registry.list(type -> this.modules.getModule(type).filter(ModuleMetadata::active).isPresent()));
    }

    /** Records what a worker runs and how it is configured, which it tells every minute along its declaration. */
    @PUT
    @Path("/{worker}")
    @PermissionsAllowed(Permission.Names.API_ENVIRONMENT_WRITE)
    @Consumes(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "204")
    public void report(
        @PathParam("worker") @Pattern(regexp = PushBackendConfig.WORKER_ID_PATTERN) String worker,
        @NotNull @Valid WorkerInfo info
    ) {
        this.registry.reported(worker, info);
    }

    /**
     * Replaces the environments declared by a worker: its assets missing from the request are deleted. The environments are
     * shared with the other workers and the aggregator, the assets are not. The last profiles the worker resolved for them
     * are then submitted to the history, which records those that changed (see {@link RecordedVersionHistory#submit}).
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
        @NotNull @Valid WorkerDeclaration declaration
    ) {
        try {
            MonitoredEnvironments environments = declaration.monitored();
            EnvironmentReconciler.Result result = this.reconcile(worker, declaration);
            this.registry.declared(worker, declared(environments), environments.allAssets().size(), families(environments));
            return Response.success(result);
        }
        catch (WebApplicationException e) {
            this.registry.declarationFailed(worker, e.getMessage());
            throw e;
        }
    }

    /**
     * Then submits the profiles the worker resolved, once its assets are declared, and names the workspaces of its
     * environments as it tells, see {@link WorkspaceService#adopt}.
     */
    private EnvironmentReconciler.Result reconcile(String worker, WorkerDeclaration declaration)
    {
        MonitoredEnvironments environments = declaration.monitored();
        for (Asset asset : environments.allAssets())
            this.validate(asset);

        try {
            EnvironmentReconciler.Result result = this.reconciler.reconcile(worker, this.qualify(worker, environments));
            for (InferredProfileSample sample : declaration.profiles())
                this.submit(worker, environments, sample);
            this.adoptWorkspaces(environments, declaration.workspaces());
            return result;
        }
        catch (EnvironmentConflictException | AssetConflictException e) {
            throw new ClientErrorException(e.getMessage(), jakarta.ws.rs.core.Response.Status.CONFLICT);
        }
    }

    /* Only those of its environments: the others are not the worker's to name */
    private void adoptWorkspaces(MonitoredEnvironments environments, Map<String, DeclaredWorkspace> declared)
    {
        environments.environments().values().stream()
            .map(MonitoredEnvironment::workspace)
            .filter(Objects::nonNull)
            .distinct()
            .forEach(id -> Optional.ofNullable(declared.get(id)).ifPresent(workspace -> this.workspaces.adopt(id, workspace.name(), workspace.description())));
    }

    private static List<WorkerStatus.DeclaredEnvironment> declared(MonitoredEnvironments environments)
    {
        return environments.environments().values().stream()
            .map(environment -> new WorkerStatus.DeclaredEnvironment(environment.id(), environment.workspace()))
            .toList();
    }

    private static Map<ServiceFamily, Integer> families(MonitoredEnvironments environments)
    {
        Map<ServiceFamily, Integer> families = new EnumMap<>(ServiceFamily.class);
        for (Asset asset : environments.allAssets())
            families.merge(asset.type().family(), 1, Integer::sum);
        return families;
    }

    private Map<String, MonitoredEnvironment> qualify(String worker, MonitoredEnvironments environments)
    {
        Map<String, MonitoredEnvironment> qualified = new LinkedHashMap<>();
        environments.environments().forEach((id, environment) -> qualified.put(
            id, new MonitoredEnvironment(environment.id(), environment.workspace(), environment.assets().stream().map(asset -> this.qualify(worker, asset)).toList())
        ));
        return qualified;
    }

    /**
     * Read with the module of the asset it was resolved for, as the declaration holds it; skipped when the declaration
     * holds no such asset, or its module cannot read the profile.
     */
    private void submit(String worker, MonitoredEnvironments environments, InferredProfileSample sample)
    {
        Optional<Asset> declared = environments.allAssets().stream()
            .filter(asset -> asset.identity().equals(sample.asset()))
            .findFirst();
        if (declared.isEmpty())
        {
            logger.debug("Skipping the profile worker {} resolved for asset {}, which it does not declare", worker, sample.asset().id());
            return;
        }
        Asset asset = this.qualify(worker, declared.get());
        this.read(asset, sample).ifPresent(profile -> this.history.submit(asset, new ResolvedProfile(profile, sample.origin(), sample.warnings()), sample.observedAt()));
    }

    private Optional<Profile> read(Asset asset, InferredProfileSample sample)
    {
        ObjectNode node = this.assetMapper.valueToTree(asset);
        node.set("profile", sample.profile());
        try {
            return Optional.of(this.assetMapper.treeToValue(node, Asset.class).profile());
        }
        catch (JacksonException e) {
            logger.warn("Skipping the profile resolved for asset {}, which its module cannot read: {}", asset.identity().id(), e.getOriginalMessage());
            return Optional.empty();
        }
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

        if (!(asset.settings() instanceof Monitorable))
            throw new BadRequestException("Asset " + asset.identity().id() + " of type " + asset.type().name() + " is not monitorable, declare it in the aggregator's environments file");
    }
}
