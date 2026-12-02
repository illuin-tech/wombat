package tech.illuin.wombat.engine.term;

import io.quarkus.resteasy.reactive.server.EndpointDisabled;
import io.quarkus.security.PermissionsAllowed;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.media.SchemaProperty;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import tech.illuin.wombat.endpoint.response.Response;
import tech.illuin.wombat.endpoint.response.Status;
import tech.illuin.wombat.feature.Feature;
import tech.illuin.wombat.security.Permission;

import java.util.List;

/**
 * Finds the terms the modules know, e.g. to suggest them for an asset property holding a term.
 */
@ApplicationScoped
@Path("api/terms")
@EndpointDisabled(name = Feature.Keys.API_READ, stringValue = "false")
@PermissionsAllowed(Permission.Names.API_MODULE_READ)
public class TermController
{
    private final TermCatalog catalog;

    public TermController(TermCatalog catalog)
    {
        this.catalog = catalog;
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", type = SchemaType.ARRAY, implementation = TermEntry.class)
    })))
    @APIResponse(responseCode = "400", description = "The format is not the one of a term, or the limit is out of bounds")
    public Response<List<TermEntry>> search(
        @QueryParam("format") @NotBlank String format,
        @QueryParam("q") String query,
        @QueryParam("limit") @DefaultValue("50") @Min(1) @Max(200) int limit
    ) {
        TermFormat termFormat = TermFormat.of(format).orElseThrow(() -> new BadRequestException("Unknown term format: " + format));
        return Response.success(this.catalog.search(termFormat.type(), query, limit).stream()
            .map(TermEntry::of)
            .toList());
    }
}
