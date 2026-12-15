package tech.illuin.wombat.endpoint.access;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.quarkus.resteasy.reactive.server.EndpointDisabled;
import io.quarkus.security.PermissionsAllowed;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.media.SchemaProperty;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import tech.illuin.wombat.endpoint.response.Response;
import tech.illuin.wombat.endpoint.response.Status;
import tech.illuin.wombat.feature.Feature;
import tech.illuin.wombat.security.AuthProperties;
import tech.illuin.wombat.security.Caller;
import tech.illuin.wombat.security.Permission;
import tech.illuin.wombat.security.PermissionInWorkspace;
import tech.illuin.wombat.security.user.RoleGrantService;
import tech.illuin.wombat.security.user.WorkspaceMember;

import java.util.List;

/**
 * The members of a workspace and their role there: admins manage them, and the workspace's own admins read them.
 */
@Path("api/workspaces/{id}/members")
@EndpointDisabled(name = Feature.Keys.ADMIN, stringValue = "false")
public class WorkspaceMemberController
{
    private final RoleGrantService roleGrants;
    private final SecurityIdentity identity;
    private final AuthProperties properties;

    public WorkspaceMemberController(RoleGrantService roleGrants, SecurityIdentity identity, AuthProperties properties)
    {
        this.roleGrants = roleGrants;
        this.identity = identity;
        this.properties = properties;
    }

    @GET
    @PermissionInWorkspace(value = Permission.API_WORKSPACE_MANAGE, pathParameter = "id")
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", type = SchemaType.ARRAY, implementation = WorkspaceMember.class)
    })))
    @APIResponse(responseCode = "404", description = "Unknown workspace")
    public Response<List<WorkspaceMember>> list(@PathParam("id") String workspace)
    {
        return Response.success(this.roleGrants.members(workspace));
    }

    @PUT
    @Path("/{userId}")
    @PermissionsAllowed(Permission.Names.API_WORKSPACE_MANAGE)
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class)
    })))
    @APIResponse(responseCode = "400", description = "Unknown role")
    @APIResponse(responseCode = "404", description = "Unknown workspace or user")
    public Response<Void> grant(@PathParam("id") String id, @PathParam("userId") String userId, @NotNull @Valid WorkspaceMemberRequest request)
    {
        this.roleGrants.grantWorkspace(this.caller(), id, userId, request.role());
        return Response.status("Granted");
    }

    @DELETE
    @Path("/{userId}")
    @PermissionsAllowed(Permission.Names.API_WORKSPACE_MANAGE)
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class)
    })))
    @APIResponse(responseCode = "404", description = "Unknown workspace or user")
    public Response<Void> revoke(@PathParam("id") String id, @PathParam("userId") String userId)
    {
        this.roleGrants.revokeWorkspace(this.caller(), id, userId);
        return Response.status("Removed");
    }

    /* Members are recorded users: there are none without authentication */
    private Caller caller()
    {
        if (!this.properties.enabled())
            throw new NotFoundException();
        return Caller.from(this.identity, this.properties);
    }

    /**
     * @param role {@code user} reads the workspace's environments and simulations, {@code admin} also edits them
     */
    public record WorkspaceMemberRequest(
        @NotBlank @JsonProperty("role") @Schema(required = true, enumeration = {"user", "admin"}) String role
    ) {}
}
