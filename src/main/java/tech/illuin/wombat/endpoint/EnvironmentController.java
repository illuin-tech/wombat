package tech.illuin.wombat.endpoint;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.quarkus.resteasy.reactive.server.EndpointDisabled;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.validation.Valid;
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
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.jboss.resteasy.reactive.ResponseStatus;
import tech.illuin.wombat.endpoint.response.Response;
import tech.illuin.wombat.endpoint.response.Status;
import tech.illuin.wombat.engine.context.SlugHelper;
import tech.illuin.wombat.engine.context.asset.model.AssetHistoryInfo;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetRepository;
import tech.illuin.wombat.engine.context.environment.EnvironmentConflictException;
import tech.illuin.wombat.engine.context.environment.EnvironmentService;
import tech.illuin.wombat.engine.context.environment.UnknownEnvironmentException;
import tech.illuin.wombat.engine.context.environment.model.EnvironmentFilter;
import tech.illuin.wombat.engine.context.environment.model.EnvironmentInfo;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentEntity;
import tech.illuin.wombat.engine.workspace.UnknownWorkspaceException;
import tech.illuin.wombat.engine.workspace.model.Moved;
import tech.illuin.wombat.feature.Feature;
import tech.illuin.wombat.persistence.backend.api.repository.Slice;
import tech.illuin.wombat.security.Caller;
import tech.illuin.wombat.security.Permission;
import tech.illuin.wombat.security.PermissionInWorkspace;

import java.util.List;
import java.util.Objects;

import static jakarta.ws.rs.core.Response.Status.CONFLICT;

/**
 * The environments, with their assets and the per-asset change history. Those declared by the monitored-environments
 * file or a worker are provisioned, kept in sync by the {@link tech.illuin.wombat.engine.context.EnvironmentReconciler}
 * and read-only here; the others are managed through this API. Soft-deleted environments are unknown.
 * <p>
 * Every endpoint acts in the workspace named by {@code workspace}, the default one when absent: an environment of
 * another workspace is unknown.
 */
@Path("api/environments")
@EndpointDisabled(name = Feature.Keys.API_ENVIRONMENTS, stringValue = "false")
@PermissionInWorkspace(Permission.API_ENVIRONMENT_READ)
public class EnvironmentController
{
    private final EnvironmentService service;
    private final AssetRepository assetRepository;
    private final AssetConfigHistoryRepository historyRepository;
    private final SecurityIdentity identity;

    public EnvironmentController(
        EnvironmentService service,
        AssetRepository assetRepository,
        AssetConfigHistoryRepository historyRepository,
        SecurityIdentity identity
    ) {
        this.service = service;
        this.assetRepository = assetRepository;
        this.historyRepository = historyRepository;
        this.identity = identity;
    }

    /**
     * @param query    only the environments whose id, name or description contains it, ignoring case
     * @param statuses only the environments with one of these: {@code active}, {@code disabled}, {@code provisioned}
     * @param limit    the most environments to return, every one when absent
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(
        responseCode = "200",
        description = "The environments by name, from offset; status.metadata.total counts those matching the filters",
        content = @Content(
            mediaType = MediaType.APPLICATION_JSON,
            schema = @Schema(
                properties = {
                    @SchemaProperty(name = "status", implementation = Status.class),
                    @SchemaProperty(name = "payload", type = SchemaType.ARRAY, implementation = EnvironmentInfo.class)
                }
            )
        )
    )
    @APIResponse(responseCode = "400", description = "A status is not one, or the offset or limit is out of bounds")
    public Response<List<EnvironmentInfo>> list(
        @QueryParam("workspace") String workspace,
        @QueryParam("q") String query,
        @QueryParam("status") List<String> statuses,
        @QueryParam("offset") @DefaultValue("0") @Min(0) int offset,
        @QueryParam("limit") @Min(1) @Max(200) Integer limit
    ) {
        EnvironmentFilter filter;
        try {
            filter = EnvironmentFilter.of(query, statuses);
        }
        catch (IllegalArgumentException e) {
            throw new BadRequestException(e.getMessage());
        }
        return Response.success(this.service.list(workspace, filter, new Slice(offset, limit)).map(this::toInfo));
    }

    @GET
    @Path("/{id}")
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = EnvironmentInfo.class)
    })))
    @APIResponse(responseCode = "404", description = "Unknown environment")
    public Response<EnvironmentInfo> get(@QueryParam("workspace") String workspace, @PathParam("id") String id)
    {
        try {
            return Response.success(this.toInfo(this.service.get(workspace, id)));
        }
        catch (UnknownEnvironmentException e) {
            throw new NotFoundException(e.getMessage());
        }
    }

    @GET
    @Path("/{uuid}/uuid")
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = EnvironmentInfo.class)
    })))
    @APIResponse(responseCode = "404", description = "Unknown environment")
    public Response<EnvironmentInfo> getByUuid(@QueryParam("workspace") String workspace, @PathParam("uuid") String uuid)
    {
        try {
            return Response.success(this.toInfo(this.service.getByUuid(workspace, uuid)));
        }
        catch (UnknownEnvironmentException e) {
            throw new NotFoundException(e.getMessage());
        }
    }

    @POST
    @PermissionInWorkspace(Permission.API_ENVIRONMENT_WRITE)
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @ResponseStatus(201)
    @APIResponse(responseCode = "201", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = EnvironmentInfo.class)
    })))
    @APIResponse(responseCode = "400", description = "Invalid payload")
    @APIResponse(responseCode = "404", description = "Unknown workspace")
    @APIResponse(responseCode = "409", description = "An environment with this id already exists, in any workspace")
    public Response<EnvironmentInfo> create(@QueryParam("workspace") String workspace, @NotNull @Valid EnvironmentCreateRequest request)
    {
        try {
            return Response.success(this.toInfo(this.service.create(workspace, request.id(), request.name(), request.description(), request.disabled())));
        }
        catch (UnknownWorkspaceException e) {
            throw new NotFoundException(e.getMessage());
        }
        catch (EnvironmentConflictException e) {
            throw new ClientErrorException(e.getMessage(), CONFLICT);
        }
    }

    @PUT
    @Path("/{id}")
    @PermissionInWorkspace(Permission.API_ENVIRONMENT_WRITE)
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = EnvironmentInfo.class)
    })))
    @APIResponse(responseCode = "400", description = "Invalid payload")
    @APIResponse(responseCode = "404", description = "Unknown environment")
    @APIResponse(responseCode = "409", description = "The environment is provisioned")
    public Response<EnvironmentInfo> update(@QueryParam("workspace") String workspace, @PathParam("id") String id, @NotNull @Valid EnvironmentUpdateRequest request)
    {
        try {
            return Response.success(this.toInfo(this.service.update(workspace, id, request.name(), request.description(), request.disabled())));
        }
        catch (UnknownEnvironmentException e) {
            throw new NotFoundException(e.getMessage());
        }
        catch (EnvironmentConflictException e) {
            throw new ClientErrorException(e.getMessage(), CONFLICT);
        }
    }

    @DELETE
    @Path("/{id}")
    @PermissionInWorkspace(Permission.API_ENVIRONMENT_WRITE)
    @APIResponse(responseCode = "204", description = "Soft-deleted")
    @APIResponse(responseCode = "404", description = "Unknown environment")
    @APIResponse(responseCode = "409", description = "The environment is provisioned, or still holds assets")
    public void delete(@QueryParam("workspace") String workspace, @PathParam("id") String id)
    {
        try {
            this.service.delete(workspace, id);
        }
        catch (UnknownEnvironmentException e) {
            throw new NotFoundException(e.getMessage());
        }
        catch (EnvironmentConflictException e) {
            throw new ClientErrorException(e.getMessage(), CONFLICT);
        }
    }

    /**
     * Moves environments, with their assets, from the request's workspace to another, all or none. Ids are global, so
     * they and the API paths do not change.
     */
    @POST
    @Path("/move")
    @PermissionInWorkspace(Permission.API_ENVIRONMENT_WRITE)
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = Moved.class)
    })))
    @APIResponse(responseCode = "400", description = "Invalid payload, or the environments are already there")
    @APIResponse(responseCode = "403", description = "Moving there also requires " + Permission.Names.API_ENVIRONMENT_WRITE + " in the target workspace")
    @APIResponse(responseCode = "404", description = "Unknown target workspace, or environments missing from this one")
    @APIResponse(responseCode = "409", description = "Provisioned environments, whose declaration sets their workspace")
    public Response<Moved> move(@QueryParam("workspace") String workspace, @NotNull @Valid MoveRequest request)
    {
        if (Objects.equals(workspace, request.to()))
            throw new BadRequestException("The environments are already in that workspace");
        if (!Caller.grants(this.identity).allows(Permission.API_ENVIRONMENT_WRITE, request.to()))
            throw new ForbiddenException("Moving there requires " + Permission.Names.API_ENVIRONMENT_WRITE + " in the target workspace");
        try {
            return Response.success(new Moved(this.service.move(workspace, request.ids(), request.to()), List.of()));
        }
        catch (UnknownWorkspaceException | UnknownEnvironmentException e) {
            throw new NotFoundException(e.getMessage());
        }
        catch (EnvironmentConflictException e) {
            throw new ClientErrorException(e.getMessage(), CONFLICT);
        }
    }

    @GET
    @Path("/{id}/assets/{assetId}/history")
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(
        responseCode = "200",
        content = @Content(
            mediaType = MediaType.APPLICATION_JSON,
            schema = @Schema(
                properties = {
                    @SchemaProperty(name = "status", implementation = Status.class),
                    @SchemaProperty(name = "payload", type = SchemaType.ARRAY, implementation = AssetHistoryInfo.class)
                }
            )
        )
    )
    public Response<List<AssetHistoryInfo>> history(@QueryParam("workspace") String workspace, @PathParam("id") String id, @PathParam("assetId") String assetId)
    {
        try {
            this.service.get(workspace, id);
            return Response.success(
                this.historyRepository.findByAsset(assetId).stream()
                    .map(AssetHistoryInfo::from)
                    .toList()
            );
        }
        catch (UnknownEnvironmentException e) {
            throw new NotFoundException(e.getMessage());
        }
    }

    private EnvironmentInfo toInfo(EnvironmentEntity entity)
    {
        return EnvironmentInfo.from(entity, this.assetRepository.findVisibleByEnvironment(entity.id));
    }

    public record EnvironmentCreateRequest(
        @NotBlank @Size(max = 64) @Pattern(regexp = SlugHelper.PATTERN, message = SlugHelper.MESSAGE) @JsonProperty("id") @Schema(required = true) String id,
        @NotBlank @Size(max = 255) @JsonProperty("name") @Schema(required = true) String name,
        @Size(max = 4096) @JsonProperty("description") String description,
        @JsonProperty("disabled") boolean disabled
    ) {}

    /**
     * Replaces the editable fields of an environment; its id is immutable.
     */
    public record EnvironmentUpdateRequest(
        @NotBlank @Size(max = 255) @JsonProperty("name") @Schema(required = true) String name,
        @Size(max = 4096) @JsonProperty("description") String description,
        @JsonProperty("disabled") boolean disabled
    ) {}
}
