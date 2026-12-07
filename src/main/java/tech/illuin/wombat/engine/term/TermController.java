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
import tech.illuin.wombat.core.module.WombatServices;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.TermResolution.Match;
import tech.illuin.wombat.core.term.TermResolver.Equivalent;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.endpoint.response.Response;
import tech.illuin.wombat.endpoint.response.Status;
import tech.illuin.wombat.feature.Feature;
import tech.illuin.wombat.security.Permission;

import java.util.List;
import java.util.Map;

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
    private final WombatServices services;

    public TermController(TermCatalog catalog, WombatServices services)
    {
        this.catalog = catalog;
        this.services = services;
    }

    /**
     * @param sort  {@code key} (the default: the terms starting with {@code q} first), {@code name}, {@code vocabulary},
     *              or {@code metadata.<key>}, e.g. {@code metadata.input-price}
     * @param order {@code asc} (the default) or {@code desc}
     * @param has    a metadata key the terms must give, e.g. {@code input-price}
     * @param linked {@code true} for the terms linked to a wombat term, {@code false} for the others: the work list
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = TermSearchResponse.class)
    })))
    @APIResponse(responseCode = "400", description = "The format, vocabulary, sort, order or metadata key is not one, or the offset or limit is out of bounds")
    public Response<TermSearchResponse> search(
        @QueryParam("format") String format,
        @QueryParam("vocabulary") String vocabulary,
        @QueryParam("q") String query,
        @QueryParam("sort") String sort,
        @QueryParam("order") @DefaultValue("asc") String order,
        @QueryParam("has") String has,
        @QueryParam("linked") Boolean linked,
        @QueryParam("offset") @DefaultValue("0") @Min(0) int offset,
        @QueryParam("limit") @DefaultValue("50") @Min(1) @Max(200) int limit
    ) {
        TermFormat termFormat = format == null || format.isBlank() ? null : termFormat(format);
        if (!order.equals("asc") && !order.equals("desc"))
            throw new BadRequestException("Not an order: " + order);
        TermQuery search;
        try {
            search = new TermQuery(termFormat, vocabulary(vocabulary), query, has == null || has.isBlank() ? null : has, linked, TermQuery.Sort.of(sort), order.equals("desc"), offset, limit);
        }
        catch (IllegalArgumentException e) {
            throw new BadRequestException(e.getMessage());
        }
        TermPage page = this.catalog.search(search);
        return Response.success(TermSearchResponse.of(page, this.catalog.heads(page.entries())));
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
            .map(entry -> TermEntryResponse.of(entry, this.catalog.heads(List.of(entry)).get(entry.term().value())))
            .orElseThrow(() -> new NotFoundException("No module lists " + format + " " + term)));
    }

    /**
     * @param vocabulary only the equivalents of this vocabulary, any when blank
     * @param kind       {@code same} for what names the same thing, {@code variant} for the variants; any when blank
     * @param has        only the equivalents giving this metadata key, e.g. {@code input-price}
     */
    @GET
    @Path("equivalents")
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = EquivalentsResponse.class)
    })))
    @APIResponse(responseCode = "400", description = "The format, vocabulary or kind is not one, or the term is blank")
    @APIResponse(responseCode = "404", description = "No module lists the term, and nothing its key matches does")
    public Response<EquivalentsResponse> equivalents(
        @QueryParam("format") @NotBlank String format,
        @QueryParam("term") @NotBlank String term,
        @QueryParam("vocabulary") String vocabulary,
        @QueryParam("kind") String kind,
        @QueryParam("has") String has
    ) {
        Term read = termFormat(format).read(term);
        Vocabulary only = vocabulary(vocabulary);
        if (kind != null && !kind.isBlank() && !kind.equals("same") && !kind.equals("variant"))
            throw new BadRequestException("Not a kind: " + kind);
        List<Equivalent> equivalents = this.services.terms().equivalents(read);
        TermEntry start = equivalents.getFirst().entry();
        if (this.catalog.entry(start.term()).isEmpty() && equivalents.size() == 1)
            throw new NotFoundException("No module lists " + format + " " + term);
        Map<String, String> heads = this.catalog.heads(List.of(start));
        String head = start.term().vocabulary().equals(Vocabulary.WOMBAT) ? start.term().value() : heads.get(start.term().value());
        return Response.success(new EquivalentsResponse(
            TermEntryResponse.of(start, head),
            head,
            equivalents.stream()
                .filter(equivalent -> only == null || equivalent.entry().term().vocabulary().equals(only))
                .filter(equivalent -> kind == null || kind.isBlank() || kind.equals("variant") == (equivalent.match() == Match.APPROXIMATED))
                .filter(equivalent -> has == null || has.isBlank() || equivalent.entry().metadata().containsKey(has))
                .map(equivalent -> new EquivalentsResponse.Equivalent(TermEntryResponse.of(equivalent.entry()), equivalent.match().name(), equivalent.relation()))
                .toList()
        ));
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
