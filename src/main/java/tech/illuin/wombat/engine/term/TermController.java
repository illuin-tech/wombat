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
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.media.SchemaProperty;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.endpoint.response.Response;
import tech.illuin.wombat.endpoint.response.Status;
import tech.illuin.wombat.feature.Feature;
import tech.illuin.wombat.security.Permission;

import java.util.List;

/**
 * Finds the terms the modules know, with what their vocabularies say about them: to suggest them for an asset property
 * holding a term, and to browse them in the Encyclopaedia.
 */
@ApplicationScoped
@Path("api/terms")
@EndpointDisabled(name = Feature.Keys.API_READ, stringValue = "false")
@PermissionsAllowed(Permission.Names.API_TERM_READ)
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
        @SchemaProperty(name = "payload", implementation = TermSearchResponse.class)
    })))
    @APIResponse(responseCode = "400", description = "The format is not the one of a term, the vocabulary is not one, or the offset or limit is out of bounds")
    public Response<TermSearchResponse> search(
        @QueryParam("format") String format,
        @QueryParam("vocabulary") String vocabulary,
        @QueryParam("q") String query,
        @QueryParam("offset") @DefaultValue("0") @Min(0) int offset,
        @QueryParam("limit") @DefaultValue("50") @Min(1) @Max(200) int limit
    ) {
        Class<? extends Term> type = format == null || format.isBlank() ? null : termFormat(format).type();
        return Response.success(TermSearchResponse.of(this.catalog.search(type, vocabulary(vocabulary), query, offset, limit)));
    }

    @GET
    @Path("entry")
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = TermEntryResponse.class)
    })))
    @APIResponse(responseCode = "400", description = "The format is not the one of a term, or the term is blank")
    @APIResponse(responseCode = "404", description = "No module lists the term")
    public Response<TermEntryResponse> entry(
        @QueryParam("format") @NotBlank String format,
        @QueryParam("term") @NotBlank String term
    ) {
        Term read = termFormat(format).read(term);
        return Response.success(this.catalog.entry(read)
            .map(TermEntryResponse::of)
            .orElseThrow(() -> new NotFoundException("No module lists " + format + " " + term)));
    }

    @GET
    @Path("vocabularies")
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", type = SchemaType.ARRAY, implementation = VocabularyState.class)
    })))
    public Response<List<VocabularyState>> vocabularies()
    {
        return Response.success(this.catalog.vocabularies());
    }

    @GET
    @Path("glossary")
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", type = SchemaType.ARRAY, implementation = GlossaryKeyResponse.class)
    })))
    public Response<List<GlossaryKeyResponse>> glossary()
    {
        return Response.success(GlossaryKeyResponse.all());
    }

    private static TermFormat termFormat(String format)
    {
        return TermFormat.of(format).orElseThrow(() -> new BadRequestException("Unknown term format: " + format));
    }

    private static Vocabulary vocabulary(String prefix)
    {
        if (prefix == null || prefix.isBlank())
            return null;
        try {
            return Vocabulary.of(prefix);
        }
        catch (IllegalArgumentException e) {
            throw new BadRequestException("Not a vocabulary: " + prefix);
        }
    }
}
