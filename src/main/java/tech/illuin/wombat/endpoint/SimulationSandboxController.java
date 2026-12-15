package tech.illuin.wombat.endpoint;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import tools.jackson.databind.node.ObjectNode;
import io.quarkus.resteasy.reactive.server.EndpointDisabled;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.media.SchemaProperty;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.jboss.resteasy.reactive.ResponseStatus;
import tech.illuin.wombat.core.evaluation.AssetEvaluation.EvaluationType;
import tech.illuin.wombat.endpoint.response.Response;
import tech.illuin.wombat.endpoint.response.Status;
import tech.illuin.wombat.engine.context.SlugHelper;
import tech.illuin.wombat.engine.context.asset.InvalidAssetException;
import tech.illuin.wombat.engine.context.asset.UnknownAssetException;
import tech.illuin.wombat.engine.context.environment.UnknownEnvironmentException;
import tech.illuin.wombat.engine.simulation.SimulationAssetConflictException;
import tech.illuin.wombat.engine.simulation.SimulationAssetService;
import tech.illuin.wombat.engine.simulation.SimulationConflictException;
import tech.illuin.wombat.engine.simulation.SimulationPeriod;
import tech.illuin.wombat.engine.simulation.SimulationService;
import tech.illuin.wombat.engine.simulation.UnknownSimulationAssetException;
import tech.illuin.wombat.engine.simulation.UnknownSimulationException;
import tech.illuin.wombat.engine.simulation.evaluation.SimulationEvaluation;
import tech.illuin.wombat.engine.simulation.evaluation.SimulationEvaluator;
import tech.illuin.wombat.engine.simulation.model.SimulationAssetInfo;
import tech.illuin.wombat.engine.simulation.model.SimulationInfo;
import tech.illuin.wombat.engine.simulation.model.SimulationSummary;
import tech.illuin.wombat.engine.simulation.persistence.SimulationAssetEntity;
import tech.illuin.wombat.engine.simulation.persistence.SimulationEntity;
import tech.illuin.wombat.engine.workspace.UnknownWorkspaceException;
import tech.illuin.wombat.engine.workspace.model.Moved;
import tech.illuin.wombat.feature.Feature;
import tech.illuin.wombat.persistence.backend.api.repository.Slice;
import tech.illuin.wombat.security.Caller;
import tech.illuin.wombat.security.Grants;
import tech.illuin.wombat.security.Permission;
import tech.illuin.wombat.security.PermissionInWorkspace;

import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.Map;
import java.util.Set;

import static jakarta.ws.rs.core.Response.Status.CONFLICT;

/**
 * The simulation sandbox: simulations of their own, holding asset definitions that are evaluated on demand and never
 * monitored. A sandboxed asset's id is unique within its simulation only, and a copy of a real asset is a snapshot,
 * synced from its source on demand. Unrelated to the stateless {@link SimulationController}, apart from the path.
 * <p>
 * Every endpoint acts in the workspace named by {@code workspace}, the default one when absent: a simulation of another
 * workspace is unknown. Copies may come from environments of any workspace.
 */
@Path("api/simulation/sandbox")
@EndpointDisabled(name = Feature.Keys.API_READ, stringValue = "false")
@PermissionInWorkspace(Permission.API_SIMULATION_READ)
public class SimulationSandboxController
{
    private final SimulationService service;
    private final SimulationAssetService assetService;
    private final SimulationEvaluator simulationEvaluator;
    private final SecurityIdentity identity;

    public SimulationSandboxController(
        SimulationService service,
        SimulationAssetService assetService,
        SimulationEvaluator simulationEvaluator,
        SecurityIdentity identity
    ) {
        this.service = service;
        this.assetService = assetService;
        this.simulationEvaluator = simulationEvaluator;
        this.identity = identity;
    }

    /**
     * @param query only the simulations whose id, name, description or source environment's name contains it, ignoring
     *              case
     * @param limit the most simulations to return, every one when absent
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(
        responseCode = "200",
        description = "The simulations by name, from offset; status.metadata.total counts those matching the filter",
        content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
            @SchemaProperty(name = "status", implementation = Status.class),
            @SchemaProperty(name = "payload", type = SchemaType.ARRAY, implementation = SimulationSummary.class)
        }))
    )
    @APIResponse(responseCode = "400", description = "The offset or limit is out of bounds")
    public Response<List<SimulationSummary>> list(
        @QueryParam("workspace") String workspace,
        @QueryParam("q") String query,
        @QueryParam("offset") @DefaultValue("0") @Min(0) int offset,
        @QueryParam("limit") @Min(1) @Max(200) Integer limit
    ) {
        Map<String, Long> counts = this.service.assetCounts();
        Map<String, String> environmentNames = this.service.environmentNames();
        return Response.success(this.service.list(workspace, query, new Slice(offset, limit)).map(simulation -> SimulationSummary.from(
            simulation,
            simulation.sourceEnvironmentId == null ? null : environmentNames.get(simulation.sourceEnvironmentId),
            counts.getOrDefault(simulation.id, 0L)
        )));
    }

    @GET
    @Path("/{id}")
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = SimulationInfo.class)
    })))
    @APIResponse(responseCode = "404", description = "Unknown simulation")
    public Response<SimulationInfo> get(@QueryParam("workspace") String workspace, @PathParam("id") String id)
    {
        try {
            return Response.success(this.toInfo(this.service.get(workspace, id)));
        }
        catch (UnknownSimulationException e) {
            throw new NotFoundException(e.getMessage());
        }
    }

    @POST
    @PermissionInWorkspace(Permission.API_SIMULATION_WRITE)
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @ResponseStatus(201)
    @APIResponse(responseCode = "201", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = SimulationInfo.class)
    })))
    @APIResponse(responseCode = "400", description = "Invalid payload, or an asset that cannot be copied")
    @APIResponse(responseCode = "403", description = "Copying assets also requires " + Permission.Names.API_ASSET_READ)
    @APIResponse(responseCode = "404", description = "Unknown workspace, source environment, or asset in it")
    @APIResponse(responseCode = "409", description = "A simulation with this id already exists, in any workspace")
    public Response<SimulationInfo> create(@QueryParam("workspace") String workspace, @NotNull @Valid SimulationCreateRequest request)
    {
        if (!request.assetIds().isEmpty())
            this.requireAssetRead();
        try {
            return Response.success(this.toInfo(this.service.create(
                workspace, request.id(), request.name(), request.description(), request.notes(), request.referenceWindow(),
                request.sourceEnvironmentId(), request.assetIds(), this.readable()
            )));
        }
        catch (UnknownWorkspaceException | UnknownEnvironmentException | UnknownAssetException e) {
            throw new NotFoundException(e.getMessage());
        }
        catch (SimulationConflictException e) {
            throw new ClientErrorException(e.getMessage(), CONFLICT);
        }
        catch (InvalidAssetException e) {
            throw new BadRequestException(e.getMessage());
        }
    }

    @PUT
    @Path("/{id}")
    @PermissionInWorkspace(Permission.API_SIMULATION_WRITE)
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = SimulationInfo.class)
    })))
    @APIResponse(responseCode = "400", description = "Invalid payload")
    @APIResponse(responseCode = "404", description = "Unknown simulation")
    public Response<SimulationInfo> update(@QueryParam("workspace") String workspace, @PathParam("id") String id, @NotNull @Valid SimulationUpdateRequest request)
    {
        try {
            return Response.success(this.toInfo(this.service.update(workspace, id, request.name(), request.description(), request.notes(), request.referenceWindow())));
        }
        catch (UnknownSimulationException e) {
            throw new NotFoundException(e.getMessage());
        }
    }

    @POST
    @Path("/{id}/duplicate")
    @PermissionInWorkspace(Permission.API_SIMULATION_WRITE)
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @ResponseStatus(201)
    @APIResponse(responseCode = "201", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = SimulationInfo.class)
    })))
    @APIResponse(responseCode = "400", description = "Invalid payload")
    @APIResponse(responseCode = "404", description = "Unknown simulation")
    @APIResponse(responseCode = "409", description = "A simulation with this id already exists")
    public Response<SimulationInfo> duplicate(@QueryParam("workspace") String workspace, @PathParam("id") String id, @NotNull @Valid SimulationDuplicateRequest request)
    {
        try {
            return Response.success(this.toInfo(this.service.duplicate(workspace, id, request.id(), request.name())));
        }
        catch (UnknownSimulationException e) {
            throw new NotFoundException(e.getMessage());
        }
        catch (SimulationConflictException e) {
            throw new ClientErrorException(e.getMessage(), CONFLICT);
        }
    }

    @DELETE
    @Path("/{id}")
    @PermissionInWorkspace(Permission.API_SIMULATION_WRITE)
    @APIResponse(responseCode = "204", description = "Deleted, with its assets")
    @APIResponse(responseCode = "404", description = "Unknown simulation")
    public void delete(@QueryParam("workspace") String workspace, @PathParam("id") String id)
    {
        try {
            this.service.delete(workspace, id);
        }
        catch (UnknownSimulationException e) {
            throw new NotFoundException(e.getMessage());
        }
    }

    @POST
    @Path("/{id}/evaluation")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = SimulationEvaluation.class)
    })))
    @APIResponse(responseCode = "400", description = "Invalid payload")
    @APIResponse(responseCode = "404", description = "Unknown simulation")
    public Response<SimulationEvaluation> evaluate(@QueryParam("workspace") String workspace, @PathParam("id") String id, @RequestBody(required = false) @Valid SimulationEvaluationRequest request)
    {
        SimulationEvaluationRequest options = request != null ? request : new SimulationEvaluationRequest(null, null);
        try {
            SimulationEntity simulation = this.service.get(workspace, id);
            SimulationPeriod window = options.referenceWindow() != null ? options.referenceWindow() : simulation.referenceWindow;
            return Response.success(this.simulationEvaluator.evaluate(id, this.assetService.list(workspace, id), window, options.scopes()));
        }
        catch (UnknownSimulationException e) {
            throw new NotFoundException(e.getMessage());
        }
    }

    @GET
    @Path("/{id}/assets")
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", type = SchemaType.ARRAY, implementation = SimulationAssetInfo.class)
    })))
    @APIResponse(responseCode = "404", description = "Unknown simulation")
    public Response<List<SimulationAssetInfo>> listAssets(@QueryParam("workspace") String workspace, @PathParam("id") String id)
    {
        try {
            return Response.success(this.assetService.describe(this.assetService.list(workspace, id)));
        }
        catch (UnknownSimulationException e) {
            throw new NotFoundException(e.getMessage());
        }
    }

    @GET
    @Path("/{id}/assets/{assetId}")
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = SimulationAssetInfo.class)
    })))
    @APIResponse(responseCode = "404", description = "Unknown simulation or asset")
    public Response<SimulationAssetInfo> getAsset(@QueryParam("workspace") String workspace, @PathParam("id") String id, @PathParam("assetId") String assetId)
    {
        try {
            return Response.success(this.toInfo(this.assetService.get(workspace, id, assetId)));
        }
        catch (UnknownSimulationException | UnknownSimulationAssetException e) {
            throw new NotFoundException(e.getMessage());
        }
    }

    @POST
    @Path("/{id}/assets")
    @PermissionInWorkspace(Permission.API_SIMULATION_WRITE)
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @ResponseStatus(201)
    @APIResponse(responseCode = "201", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = SimulationAssetInfo.class)
    })))
    @APIResponse(responseCode = "400", description = "Invalid payload, unknown asset type or invalid properties")
    @APIResponse(responseCode = "403", description = "Copying an asset also requires " + Permission.Names.API_ASSET_READ)
    @APIResponse(responseCode = "404", description = "Unknown simulation, or source asset")
    @APIResponse(responseCode = "409", description = "An asset with this id already exists in the simulation")
    public Response<SimulationAssetInfo> createAsset(@QueryParam("workspace") String workspace, @PathParam("id") String id, @NotNull @Valid SimulationAssetCreateRequest request)
    {
        if (request.sourceAssetId() != null)
            this.requireAssetRead();
        try {
            return Response.success(this.toInfo(this.assetService.create(
                this.service.get(workspace, id), request.id(), request.name(), request.description(), request.notes(),
                request.sourceAssetId(), request.type(), request.properties(), this.readable()
            )));
        }
        catch (UnknownSimulationException | UnknownAssetException e) {
            throw new NotFoundException(e.getMessage());
        }
        catch (SimulationAssetConflictException e) {
            throw new ClientErrorException(e.getMessage(), CONFLICT);
        }
        catch (InvalidAssetException e) {
            throw new BadRequestException(e.getMessage());
        }
    }

    @PUT
    @Path("/{id}/assets/{assetId}")
    @PermissionInWorkspace(Permission.API_SIMULATION_WRITE)
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = SimulationAssetInfo.class)
    })))
    @APIResponse(responseCode = "400", description = "Invalid payload or properties")
    @APIResponse(responseCode = "404", description = "Unknown simulation or asset")
    public Response<SimulationAssetInfo> updateAsset(
        @QueryParam("workspace") String workspace,
        @PathParam("id") String id,
        @PathParam("assetId") String assetId,
        @NotNull @Valid SimulationAssetUpdateRequest request
    ) {
        try {
            return Response.success(this.toInfo(this.assetService.update(
                workspace, id, assetId, request.name(), request.description(), request.notes(), request.properties()
            )));
        }
        catch (UnknownSimulationException | UnknownSimulationAssetException e) {
            throw new NotFoundException(e.getMessage());
        }
        catch (InvalidAssetException e) {
            throw new BadRequestException(e.getMessage());
        }
    }

    @DELETE
    @Path("/{id}/assets/{assetId}")
    @PermissionInWorkspace(Permission.API_SIMULATION_WRITE)
    @APIResponse(responseCode = "204", description = "Deleted")
    @APIResponse(responseCode = "404", description = "Unknown simulation or asset")
    public void deleteAsset(@QueryParam("workspace") String workspace, @PathParam("id") String id, @PathParam("assetId") String assetId)
    {
        try {
            this.assetService.delete(workspace, id, assetId);
        }
        catch (UnknownSimulationException | UnknownSimulationAssetException e) {
            throw new NotFoundException(e.getMessage());
        }
    }

    @POST
    @Path("/{id}/assets/{assetId}/sync")
    @PermissionInWorkspace(Permission.API_SIMULATION_WRITE)
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = SimulationAssetInfo.class)
    })))
    @APIResponse(responseCode = "403", description = "Syncing also requires " + Permission.Names.API_ASSET_READ)
    @APIResponse(responseCode = "404", description = "Unknown simulation or asset")
    @APIResponse(responseCode = "409", description = "The asset has no source, or it was deleted")
    public Response<SimulationAssetInfo> syncAsset(@QueryParam("workspace") String workspace, @PathParam("id") String id, @PathParam("assetId") String assetId)
    {
        this.requireAssetRead();
        try {
            return Response.success(this.toInfo(this.assetService.sync(workspace, id, assetId, this.readable())));
        }
        catch (UnknownSimulationException | UnknownSimulationAssetException | UnknownAssetException e) {
            throw new NotFoundException(e.getMessage());
        }
        catch (SimulationAssetConflictException e) {
            throw new ClientErrorException(e.getMessage(), CONFLICT);
        }
    }

    /**
     * Moves simulations, with their assets, from the request's workspace to another, all or none. Ids are global, so
     * they and the API paths do not change, and copies keep their sources.
     */
    @POST
    @Path("/move")
    @PermissionInWorkspace(Permission.API_SIMULATION_WRITE)
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = Moved.class)
    })))
    @APIResponse(responseCode = "400", description = "Invalid payload, or the simulations are already there")
    @APIResponse(responseCode = "403", description = "Moving there also requires " + Permission.Names.API_SIMULATION_WRITE + " in the target workspace")
    @APIResponse(responseCode = "404", description = "Unknown target workspace, or simulations missing from this one")
    public Response<Moved> move(@QueryParam("workspace") String workspace, @NotNull @Valid MoveRequest request)
    {
        if (Objects.equals(workspace, request.to()))
            throw new BadRequestException("The simulations are already in that workspace");
        if (!Caller.grants(this.identity).allows(Permission.API_SIMULATION_WRITE, request.to()))
            throw new ForbiddenException("Moving there requires " + Permission.Names.API_SIMULATION_WRITE + " in the target workspace");
        try {
            return Response.success(new Moved(List.of(), this.service.move(workspace, request.ids(), request.to())));
        }
        catch (UnknownWorkspaceException | UnknownSimulationException e) {
            throw new NotFoundException(e.getMessage());
        }
    }

    /* Copying an asset reads it, which the caller may not be allowed to anywhere */
    private void requireAssetRead()
    {
        if (!Caller.grants(this.identity).held().contains(Permission.API_ASSET_READ))
            throw new ForbiddenException("Copying assets requires the permission " + Permission.Names.API_ASSET_READ);
    }

    /* Nor in the workspace of the source: a source the caller cannot read is unknown to them */
    private Predicate<String> readable()
    {
        Grants grants = Caller.grants(this.identity);
        return workspace -> grants.allows(Permission.API_ASSET_READ, workspace);
    }

    private SimulationInfo toInfo(SimulationEntity entity)
    {
        return SimulationInfo.from(
            entity,
            this.service.sourceEnvironmentName(entity).orElse(null),
            this.assetService.describe(this.assetService.list(entity.workspaceId, entity.id))
        );
    }

    private SimulationAssetInfo toInfo(SimulationAssetEntity entity)
    {
        return this.assetService.describe(List.of(entity)).getFirst();
    }

    /**
     * @param assetIds the assets of {@code sourceEnvironmentId} to copy, none when empty
     */
    public record SimulationCreateRequest(
        @NotBlank @Size(max = SlugHelper.MAX_LENGTH) @Pattern(regexp = SlugHelper.PATTERN, message = SlugHelper.MESSAGE) @JsonProperty("id") @Schema(required = true) String id,
        @NotBlank @Size(max = 255) @JsonProperty("name") @Schema(required = true) String name,
        @Size(max = 4096) @JsonProperty("description") String description,
        @Size(max = 65536) @JsonProperty("notes") String notes,
        @JsonProperty("referenceWindow") @Schema(defaultValue = "MONTH") SimulationPeriod referenceWindow,
        @JsonProperty("sourceEnvironmentId") String sourceEnvironmentId,
        @JsonProperty("assetIds") List<@NotBlank String> assetIds
    ) {
        public SimulationCreateRequest
        {
            assetIds = assetIds != null ? assetIds : List.of();
        }

        @JsonIgnore
        @AssertTrue(message = "assets are copied from a source environment, which is missing")
        public boolean isAssetsWithSource()
        {
            return this.assetIds.isEmpty() || this.sourceEnvironmentId != null;
        }
    }

    /**
     * Replaces the editable fields of a simulation; its id and source environment are immutable.
     */
    public record SimulationUpdateRequest(
        @NotBlank @Size(max = 255) @JsonProperty("name") @Schema(required = true) String name,
        @Size(max = 4096) @JsonProperty("description") String description,
        @Size(max = 65536) @JsonProperty("notes") String notes,
        @NotNull @JsonProperty("referenceWindow") @Schema(required = true) SimulationPeriod referenceWindow
    ) {}

    public record SimulationDuplicateRequest(
        @NotBlank @Size(max = SlugHelper.MAX_LENGTH) @Pattern(regexp = SlugHelper.PATTERN, message = SlugHelper.MESSAGE) @JsonProperty("id") @Schema(required = true) String id,
        @NotBlank @Size(max = 255) @JsonProperty("name") @Schema(required = true) String name
    ) {}

    /**
     * @param scopes          what to evaluate, impact and cost when null
     * @param referenceWindow overrides the simulation's own for this evaluation only
     */
    public record SimulationEvaluationRequest(
        @JsonProperty("scopes") Set<EvaluationType> scopes,
        @JsonProperty("referenceWindow") SimulationPeriod referenceWindow
    ) {
        public SimulationEvaluationRequest
        {
            scopes = scopes != null ? Set.copyOf(scopes) : EnumSet.allOf(EvaluationType.class);
        }
    }

    /**
     * Copies {@code sourceAssetId} when given: its type, and its properties unless {@code properties} are given. The id,
     * name and description of a copy default to its source's. Without a source, {@code id}, {@code name}, {@code type}
     * and {@code properties} are required.
     */
    public record SimulationAssetCreateRequest(
        @Size(max = SlugHelper.MAX_LENGTH) @Pattern(regexp = SlugHelper.PATTERN, message = SlugHelper.MESSAGE) @JsonProperty("id") String id,
        @Size(max = 255) @JsonProperty("name") String name,
        @Size(max = 4096) @JsonProperty("description") String description,
        @Size(max = 65536) @JsonProperty("notes") String notes,
        @JsonProperty("sourceAssetId") String sourceAssetId,
        @JsonProperty("type") String type,
        @JsonProperty("properties") ObjectNode properties
    ) {
        @JsonIgnore
        @AssertTrue(message = "a name is required, unless the asset is copied")
        public boolean isNamed()
        {
            return this.name == null ? this.sourceAssetId != null : !this.name.isBlank();
        }
    }

    /**
     * Replaces the editable fields of a simulation asset; its id and type are immutable.
     */
    public record SimulationAssetUpdateRequest(
        @NotBlank @Size(max = 255) @JsonProperty("name") @Schema(required = true) String name,
        @Size(max = 4096) @JsonProperty("description") String description,
        @Size(max = 65536) @JsonProperty("notes") String notes,
        @NotNull @JsonProperty("properties") @Schema(required = true) ObjectNode properties
    ) {}
}
