package tech.illuin.wombat.endpoint;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.quarkus.resteasy.reactive.server.EndpointDisabled;
import io.quarkus.security.PermissionsAllowed;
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
import tech.illuin.wombat.engine.context.environment.UnknownEnvironmentException;
import tech.illuin.wombat.engine.simulation.UnknownSimulationException;
import tech.illuin.wombat.engine.workspace.UnknownWorkspaceException;
import tech.illuin.wombat.engine.workspace.WorkspaceService;
import tech.illuin.wombat.engine.workspace.model.Moved;
import tech.illuin.wombat.engine.workspace.model.WorkspaceInfo;
import tech.illuin.wombat.feature.Feature;
import tech.illuin.wombat.persistence.backend.api.repository.Slice;
import tech.illuin.wombat.security.Caller;
import tech.illuin.wombat.security.Grants;
import tech.illuin.wombat.security.Permission;
import tech.illuin.wombat.security.PermissionInWorkspace;
import tech.illuin.wombat.security.user.RoleGrantService;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;


/**
 * The workspaces, which govern environments and simulations: the other endpoints take one as their {@code workspace}
 * filter. The default workspace, holding everything without a workspace, has no entry here. A caller sees the workspaces
 * they are a member of, and admins every one. Also served by a worker whose environments are managed through its API, so
 * that what manages them puts them in workspaces, see {@link Feature.Keys#API_ENVIRONMENTS}.
 */
@Path("api/workspaces")
@EndpointDisabled(name = Feature.Keys.API_ENVIRONMENTS, stringValue = "false")
@PermissionsAllowed(Permission.Names.API_WORKSPACE_READ)
public class WorkspaceController
{
    /* One grapheme holding an emoji code point (flags and keycaps included), or one or two capital letters or digits */
    private static final String ICON_PATTERN = "^(?:[A-Z0-9]{1,2}|(?=\\X$)(?=.*[\\p{IsExtended_Pictographic}\\x{1F1E6}-\\x{1F1FF}\\x{20E3}]).+)?$";
    private static final String ICON_MESSAGE = "must be one emoji, or one or two capital letters or digits";

    private final WorkspaceService service;
    private final RoleGrantService roleGrants;
    private final SecurityIdentity identity;

    public WorkspaceController(WorkspaceService service, RoleGrantService roleGrants, SecurityIdentity identity)
    {
        this.service = service;
        this.roleGrants = roleGrants;
        this.identity = identity;
    }

    /**
     * @param query only the workspaces whose id, name or description contains it, ignoring case
     * @param limit the most workspaces to return, every one when absent
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(
        responseCode = "200",
        description = "The workspaces by name, from offset; status.metadata.total counts those matching the filter",
        content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
            @SchemaProperty(name = "status", implementation = Status.class),
            @SchemaProperty(name = "payload", type = SchemaType.ARRAY, implementation = WorkspaceInfo.class)
        }))
    )
    @APIResponse(responseCode = "400", description = "The offset or limit is out of bounds")
    public Response<List<WorkspaceInfo>> list(
        @QueryParam("q") String query,
        @QueryParam("offset") @DefaultValue("0") @Min(0) int offset,
        @QueryParam("limit") @Min(1) @Max(200) Integer limit
    ) {
        Grants grants = Caller.grants(this.identity);
        return Response.success(this.service.list(grants.spansWorkspaces() ? null : grants.memberOf(), query, new Slice(offset, limit)));
    }

    @GET
    @Path("/{id}")
    @PermissionInWorkspace(value = Permission.API_WORKSPACE_READ, pathParameter = "id")
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = WorkspaceInfo.class)
    })))
    @APIResponse(responseCode = "404", description = "Unknown workspace")
    public Response<WorkspaceInfo> get(@PathParam("id") String workspace)
    {
        try {
            return Response.success(this.service.get(workspace));
        }
        catch (UnknownWorkspaceException e) {
            throw new NotFoundException(e.getMessage());
        }
    }

    @POST
    @PermissionsAllowed(Permission.Names.API_WORKSPACE_MANAGE)
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @ResponseStatus(201)
    @APIResponse(responseCode = "201", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = WorkspaceInfo.class)
    })))
    @APIResponse(responseCode = "400", description = "Invalid payload")
    @APIResponse(responseCode = "409", description = "A workspace with this id already exists")
    public Response<WorkspaceInfo> create(@NotNull @Valid WorkspaceCreateRequest request)
    {
        return Response.success(this.service.create(request.id(), request.name(), request.description(), request.icon()));
    }

    @PUT
    @Path("/{id}")
    @PermissionInWorkspace(value = Permission.API_WORKSPACE_MANAGE, pathParameter = "id")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = WorkspaceInfo.class)
    })))
    @APIResponse(responseCode = "400", description = "Invalid payload")
    @APIResponse(responseCode = "404", description = "Unknown workspace")
    public Response<WorkspaceInfo> update(@PathParam("id") String workspace, @NotNull @Valid WorkspaceUpdateRequest request)
    {
        try {
            return Response.success(this.service.update(workspace, request.name(), request.description(), request.icon()));
        }
        catch (UnknownWorkspaceException e) {
            throw new NotFoundException(e.getMessage());
        }
    }

    @DELETE
    @Path("/{id}")
    @PermissionsAllowed(Permission.Names.API_WORKSPACE_MANAGE)
    @APIResponse(responseCode = "204", description = "Deleted")
    @APIResponse(responseCode = "404", description = "Unknown workspace")
    @APIResponse(responseCode = "409", description = "The workspace still holds environments or simulations")
    public void delete(@PathParam("id") String id)
    {
        try {
            this.service.delete(id);
            this.roleGrants.reload();
        }
        catch (UnknownWorkspaceException e) {
            throw new NotFoundException(e.getMessage());
        }
    }

    /**
     * Moves environments, with their assets, and simulations from the request's workspace to another, all or none. Ids
     * are global, so they and the API paths do not change. A simulation stays in the workspace of the environments it
     * copies from: a move that would split them is refused, with the joint move to offer in {@code status.metadata.joint}
     * when moving them together goes through as is.
     */
    @POST
    @Path("/move")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = Moved.class)
    })))
    @APIResponse(responseCode = "400", description = "Nothing to move, or it is already there")
    @APIResponse(responseCode = "403", description = "Moving requires editing what moves in both workspaces")
    @APIResponse(responseCode = "404", description = "Unknown workspace, or environments or simulations missing from this one")
    @APIResponse(responseCode = "409", description = "Provisioned environments, or links between simulations and environments the move would split")
    public Response<Moved> moveItems(@QueryParam("workspace") String workspace, @NotNull @Valid MoveRequest request)
    {
        if (request.environments().isEmpty() && request.simulations().isEmpty())
            throw new BadRequestException("Nothing to move: name environments or simulations");
        if (Objects.equals(workspace, request.to()))
            throw new BadRequestException("They are already in that workspace");
        Grants grants = Caller.grants(this.identity);
        for (String side : Arrays.asList(workspace, request.to()))
            if ((!request.environments().isEmpty() && !grants.allows(Permission.API_ENVIRONMENT_WRITE, side))
                || (!request.simulations().isEmpty() && !grants.allows(Permission.API_SIMULATION_WRITE, side)))
                throw new ForbiddenException("Moving them requires editing them in both workspaces");
        try {
            return Response.success(this.service.move(workspace, request.environments(), request.simulations(), request.to()));
        }
        catch (UnknownWorkspaceException | UnknownEnvironmentException | UnknownSimulationException e) {
            throw new NotFoundException(e.getMessage());
        }
    }

    /**
     * Moves every environment and simulation of the workspace to another, all or none. The emptied workspace stays, with
     * its members.
     */
    @POST
    @Path("/{id}/move")
    @PermissionInWorkspace(value = Permission.API_WORKSPACE_MANAGE, pathParameter = "id")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = Moved.class)
    })))
    @APIResponse(responseCode = "400", description = "The target is this workspace")
    @APIResponse(responseCode = "403", description = "Moving there also requires writing environments and simulations in the target workspace")
    @APIResponse(responseCode = "404", description = "Unknown workspace")
    @APIResponse(responseCode = "409", description = "Provisioned environments, whose declaration sets their workspace")
    public Response<Moved> move(@PathParam("id") String workspace, @NotNull @Valid WorkspaceMoveRequest request)
    {
        this.requireTarget(workspace, request.to());
        try {
            return Response.success(this.service.move(workspace, request.to()));
        }
        catch (UnknownWorkspaceException e) {
            throw new NotFoundException(e.getMessage());
        }
    }

    /**
     * Moves every environment and simulation of the workspace to another, makes its members members there, keeping the
     * higher role of those in both, then deletes it, all or none.
     */
    @POST
    @Path("/{id}/merge")
    @PermissionsAllowed(Permission.Names.API_WORKSPACE_MANAGE)
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = Moved.class)
    })))
    @APIResponse(responseCode = "400", description = "The target is this workspace")
    @APIResponse(responseCode = "404", description = "Unknown workspace")
    @APIResponse(responseCode = "409", description = "Provisioned environments, whose declaration sets their workspace")
    public Response<Moved> merge(@PathParam("id") String workspace, @NotNull @Valid WorkspaceMoveRequest request)
    {
        this.requireTarget(workspace, request.to());
        try {
            Moved moved = this.service.merge(workspace, request.to());
            this.roleGrants.reload();
            return Response.success(moved);
        }
        catch (UnknownWorkspaceException e) {
            throw new NotFoundException(e.getMessage());
        }
    }

    /* What moves needs writing there too: global writes for the default workspace */
    private void requireTarget(String workspace, String to)
    {
        if (Objects.equals(workspace, to))
            throw new BadRequestException("The target is this workspace");
        Grants grants = Caller.grants(this.identity);
        if (!grants.allows(Permission.API_ENVIRONMENT_WRITE, to) || !grants.allows(Permission.API_SIMULATION_WRITE, to))
            throw new ForbiddenException("Moving there requires writing environments and simulations in the target workspace");
    }

    public record WorkspaceCreateRequest(
        @NotBlank @Size(max = SlugHelper.MAX_LENGTH) @Pattern(regexp = SlugHelper.PATTERN, message = SlugHelper.MESSAGE) @JsonProperty("id") @Schema(required = true) String id,
        @NotBlank @Size(max = 255) @JsonProperty("name") @Schema(required = true) String name,
        @Size(max = 4096) @JsonProperty("description") String description,
        @Size(max = 16) @Pattern(regexp = ICON_PATTERN, message = ICON_MESSAGE) @JsonProperty("icon") @Schema(description = "An emoji, or two capital letters or digits, beside the name") String icon
    ) {}

    /**
     * Replaces the editable fields of a workspace; its id is immutable.
     */
    public record WorkspaceUpdateRequest(
        @NotBlank @Size(max = 255) @JsonProperty("name") @Schema(required = true) String name,
        @Size(max = 4096) @JsonProperty("description") String description,
        @Size(max = 16) @Pattern(regexp = ICON_PATTERN, message = ICON_MESSAGE) @JsonProperty("icon") @Schema(description = "An emoji, or two capital letters or digits, beside the name") String icon
    ) {}

    /**
     * @param to the workspace everything goes to, the default one when null
     */
    public record WorkspaceMoveRequest(@JsonProperty("to") String to) {}
}
