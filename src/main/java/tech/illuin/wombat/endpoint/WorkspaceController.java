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
import tech.illuin.wombat.engine.workspace.UnknownWorkspaceException;
import tech.illuin.wombat.engine.workspace.WorkspaceConflictException;
import tech.illuin.wombat.engine.workspace.WorkspaceService;
import tech.illuin.wombat.engine.workspace.model.WorkspaceInfo;
import tech.illuin.wombat.feature.Feature;
import tech.illuin.wombat.persistence.backend.api.repository.Slice;
import tech.illuin.wombat.security.Caller;
import tech.illuin.wombat.security.Grants;
import tech.illuin.wombat.security.Permission;
import tech.illuin.wombat.security.PermissionInWorkspace;

import java.util.List;

import static jakarta.ws.rs.core.Response.Status.CONFLICT;

/**
 * The workspaces, which govern environments and simulations: the other endpoints take one as their {@code workspace}
 * filter. The default workspace, holding everything without a workspace, has no entry here. A caller sees the workspaces
 * they are a member of, and admins every one.
 */
@Path("api/workspaces")
@EndpointDisabled(name = Feature.Keys.API_READ, stringValue = "false")
@PermissionsAllowed(Permission.Names.API_WORKSPACE_READ)
public class WorkspaceController
{
    private final WorkspaceService service;
    private final SecurityIdentity identity;

    public WorkspaceController(WorkspaceService service, SecurityIdentity identity)
    {
        this.service = service;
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
        try {
            return Response.success(this.service.create(request.id(), request.name(), request.description(), request.icon()));
        }
        catch (WorkspaceConflictException e) {
            throw new ClientErrorException(e.getMessage(), CONFLICT);
        }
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
        }
        catch (UnknownWorkspaceException e) {
            throw new NotFoundException(e.getMessage());
        }
        catch (WorkspaceConflictException e) {
            throw new ClientErrorException(e.getMessage(), CONFLICT);
        }
    }

    public record WorkspaceCreateRequest(
        @NotBlank @Size(max = SlugHelper.MAX_LENGTH) @Pattern(regexp = SlugHelper.PATTERN, message = SlugHelper.MESSAGE) @JsonProperty("id") @Schema(required = true) String id,
        @NotBlank @Size(max = 255) @JsonProperty("name") @Schema(required = true) String name,
        @Size(max = 4096) @JsonProperty("description") String description,
        @Size(max = 16) @JsonProperty("icon") @Schema(description = "An emoji shown beside the name") String icon
    ) {}

    /**
     * Replaces the editable fields of a workspace; its id is immutable.
     */
    public record WorkspaceUpdateRequest(
        @NotBlank @Size(max = 255) @JsonProperty("name") @Schema(required = true) String name,
        @Size(max = 4096) @JsonProperty("description") String description,
        @Size(max = 16) @JsonProperty("icon") @Schema(description = "An emoji shown beside the name") String icon
    ) {}
}
