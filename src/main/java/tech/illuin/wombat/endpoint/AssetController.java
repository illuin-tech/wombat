package tech.illuin.wombat.endpoint;

import com.fasterxml.jackson.annotation.JsonProperty;
import tech.illuin.wombat.engine.context.asset.persistence.AssetEntity;
import tools.jackson.databind.node.ObjectNode;
import io.quarkus.resteasy.reactive.server.EndpointDisabled;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.validation.Valid;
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
import tech.illuin.wombat.engine.context.asset.AssetConflictException;
import tech.illuin.wombat.engine.context.asset.AssetService;
import tech.illuin.wombat.engine.context.asset.InvalidAssetException;
import tech.illuin.wombat.engine.context.asset.UnknownAssetException;
import tech.illuin.wombat.engine.context.asset.model.AssetInfo;
import tech.illuin.wombat.engine.context.environment.UnknownEnvironmentException;
import tech.illuin.wombat.feature.Feature;
import tech.illuin.wombat.security.Caller;
import tech.illuin.wombat.security.Permission;
import tech.illuin.wombat.security.PermissionInWorkspace;

import java.util.List;
import java.util.Optional;

import static jakarta.ws.rs.core.Response.Status.CONFLICT;

/**
 * The assets of every environment. Those declared by the monitored-environments file or a worker are provisioned, kept
 * in sync by the {@link tech.illuin.wombat.engine.context.EnvironmentReconciler} and read-only here; the others are
 * managed through this API. Soft-deleted assets are unknown.
 * <p>
 * Every endpoint acts in the workspace named by {@code workspace}, the default one when absent: an asset belongs to its
 * environment's workspace, and is unknown from any other.
 */
@Path("api/assets")
@EndpointDisabled(name = Feature.Keys.API_ENVIRONMENTS, stringValue = "false")
@PermissionInWorkspace(Permission.API_ASSET_READ)
public class AssetController
{
    private final AssetService service;
    private final SecurityIdentity identity;

    public AssetController(AssetService service, SecurityIdentity identity)
    {
        this.service = service;
        this.identity = identity;
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", type = SchemaType.ARRAY, implementation = AssetInfo.class)
    })))
    @APIResponse(responseCode = "404", description = "Unknown environment")
    public Response<List<AssetInfo>> list(@QueryParam("workspace") String workspace, @QueryParam("environmentId") String environmentId)
    {
        try {
            List<AssetEntity> assets = this.service.list(workspace, Optional.ofNullable(environmentId));
            return Response.success(assets.stream().map(AssetInfo::from).toList());
        }
        catch (UnknownEnvironmentException e) {
            throw new NotFoundException(e.getMessage());
        }
    }

    @GET
    @Path("/{id}")
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = AssetInfo.class)
    })))
    @APIResponse(responseCode = "404", description = "Unknown asset")
    public Response<AssetInfo> get(@QueryParam("workspace") String workspace, @PathParam("id") String id)
    {
        try {
            return Response.success(AssetInfo.from(this.service.get(workspace, id)));
        }
        catch (UnknownAssetException e) {
            throw new NotFoundException(e.getMessage());
        }
    }

    @GET
    @Path("/{uuid}/uuid")
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = AssetInfo.class)
    })))
    @APIResponse(responseCode = "404", description = "Unknown asset")
    public Response<AssetInfo> getByUuid(@QueryParam("workspace") String workspace, @PathParam("uuid") String uuid)
    {
        try {
            return Response.success(AssetInfo.from(this.service.getByUuid(workspace, uuid)));
        }
        catch (UnknownAssetException e) {
            throw new NotFoundException(e.getMessage());
        }
    }

    @POST
    @PermissionInWorkspace(Permission.API_ASSET_WRITE)
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @ResponseStatus(201)
    @APIResponse(responseCode = "201", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = AssetInfo.class)
    })))
    @APIResponse(responseCode = "400", description = "Invalid payload, unknown asset type or invalid properties")
    @APIResponse(responseCode = "404", description = "Unknown environment")
    @APIResponse(responseCode = "409", description = "An asset with this id already exists")
    public Response<AssetInfo> create(@QueryParam("workspace") String workspace, @NotNull @Valid AssetCreateRequest request)
    {
        try {
            AssetEntity asset = this.service.create(
                workspace, request.id(), request.environmentId(), request.name(), request.type(), request.description(), request.disabled(), request.properties(),
                Caller.grants(this.identity).allowing(Permission.API_ASSET_WRITE)
            );
            return Response.success(AssetInfo.from(asset));
        }
        catch (UnknownEnvironmentException e) {
            throw new NotFoundException(e.getMessage());
        }
        catch (AssetConflictException e) {
            throw new ClientErrorException(e.getMessage(), CONFLICT);
        }
        catch (InvalidAssetException e) {
            throw new BadRequestException(e.getMessage());
        }
    }

    @PUT
    @Path("/{id}")
    @PermissionInWorkspace(Permission.API_ASSET_WRITE)
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = AssetInfo.class)
    })))
    @APIResponse(responseCode = "400", description = "Invalid payload or properties")
    @APIResponse(responseCode = "404", description = "Unknown asset")
    @APIResponse(responseCode = "409", description = "The asset is provisioned")
    public Response<AssetInfo> update(@QueryParam("workspace") String workspace, @PathParam("id") String id, @NotNull @Valid AssetUpdateRequest request)
    {
        try {
            AssetEntity updated = this.service.update(workspace, id, request.name(), request.description(), request.disabled(), request.properties());
            return Response.success(AssetInfo.from(updated));
        }
        catch (UnknownAssetException e) {
            throw new NotFoundException(e.getMessage());
        }
        catch (AssetConflictException e) {
            throw new ClientErrorException(e.getMessage(), CONFLICT);
        }
        catch (InvalidAssetException e) {
            throw new BadRequestException(e.getMessage());
        }
    }

    @DELETE
    @Path("/{id}")
    @PermissionInWorkspace(Permission.API_ASSET_WRITE)
    @APIResponse(responseCode = "204", description = "Soft-deleted")
    @APIResponse(responseCode = "404", description = "Unknown asset")
    @APIResponse(responseCode = "409", description = "The asset is provisioned")
    public void delete(@QueryParam("workspace") String workspace, @PathParam("id") String id)
    {
        try {
            this.service.delete(workspace, id);
        }
        catch (UnknownAssetException e) {
            throw new NotFoundException(e.getMessage());
        }
        catch (AssetConflictException e) {
            throw new ClientErrorException(e.getMessage(), CONFLICT);
        }
    }

    /**
     * The identity of the asset, and its type-specific {@code properties} (e.g. its {@code profile}) as they would be
     * declared in the monitored-environments file, in JSON.
     */
    public record AssetCreateRequest(
        @NotBlank @Size(max = 64) @Pattern(regexp = SlugHelper.PATTERN, message = SlugHelper.MESSAGE) @JsonProperty("id") @Schema(required = true) String id,
        @NotBlank @JsonProperty("environmentId") @Schema(required = true) String environmentId,
        @NotBlank @Size(max = 255) @JsonProperty("name") @Schema(required = true) String name,
        @NotBlank @JsonProperty("type") @Schema(required = true) String type,
        @Size(max = 4096) @JsonProperty("description") String description,
        @JsonProperty("disabled") boolean disabled,
        @NotNull @JsonProperty("properties") @Schema(required = true) ObjectNode properties
    ) {}

    /**
     * Replaces the editable fields of an asset; its id, environment and type are immutable.
     */
    public record AssetUpdateRequest(
        @NotBlank @Size(max = 255) @JsonProperty("name") @Schema(required = true) String name,
        @Size(max = 4096) @JsonProperty("description") String description,
        @JsonProperty("disabled") boolean disabled,
        @NotNull @JsonProperty("properties") @Schema(required = true) ObjectNode properties
    ) {}
}
