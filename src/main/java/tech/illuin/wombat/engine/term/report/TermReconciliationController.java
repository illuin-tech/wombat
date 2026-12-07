package tech.illuin.wombat.engine.term.report;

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
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.media.SchemaProperty;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.endpoint.response.Response;
import tech.illuin.wombat.endpoint.response.Status;
import tech.illuin.wombat.engine.term.TermFormat;
import tech.illuin.wombat.engine.term.persistence.TermReconciliationRepository.CoveragePage;
import tech.illuin.wombat.engine.term.reconciliation.run.Coverage.Category;
import tech.illuin.wombat.engine.term.reconciliation.run.Coverage;
import tech.illuin.wombat.engine.term.report.UnlinkedResponse.Reason;
import tech.illuin.wombat.feature.Feature;
import tech.illuin.wombat.security.Permission;

import java.util.List;
import java.util.Locale;

/**
 * The reconciliation report: what the latest run did and why the links are what they are, read-only.
 */
@ApplicationScoped
@Path("api/terms/reconciliation")
@EndpointDisabled(name = Feature.Keys.API_READ, stringValue = "false")
@PermissionsAllowed(Permission.Names.API_TERM_READ)
public class TermReconciliationController
{
    private final TermReconciliationReport report;

    private static final String NO_RUN = "No reconciliation has run yet";

    public TermReconciliationController(TermReconciliationReport report)
    {
        this.report = report;
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = ReconciliationResponse.class)
    })))
    @APIResponse(responseCode = "404", description = "No reconciliation has run yet")
    public Response<ReconciliationResponse> latest()
    {
        return Response.success(this.report.latest().orElseThrow(() -> new NotFoundException(NO_RUN)));
    }

    @GET
    @Path("rules/{format}/{id}")
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = RuleTermsResponse.class)
    })))
    @APIResponse(responseCode = "400", description = "The format is not one, or the offset or limit is out of bounds")
    @APIResponse(responseCode = "404", description = "The latest run has no rule of that id for the format, or no run has")
    public Response<RuleTermsResponse> rule(
        @PathParam("format") String format,
        @PathParam("id") String id,
        @QueryParam("offset") @DefaultValue("0") @Min(0) int offset,
        @QueryParam("limit") @DefaultValue("50") @Min(1) @Max(200) int limit
    ) {
        return Response.success(this.report.rule(termFormat(format), id, offset, limit)
            .orElseThrow(() -> new NotFoundException("The latest run has no rule " + id + " for " + format)));
    }

    @GET
    @Path("flags")
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = FlagsResponse.class)
    })))
    @APIResponse(responseCode = "400", description = "The format is not one, or the offset or limit is out of bounds")
    @APIResponse(responseCode = "404", description = "No reconciliation has run yet")
    public Response<FlagsResponse> flags(
        @QueryParam("format") @NotBlank String format,
        @QueryParam("offset") @DefaultValue("0") @Min(0) int offset,
        @QueryParam("limit") @DefaultValue("50") @Min(1) @Max(200) int limit
    ) {
        return Response.success(this.report.flags(termFormat(format), offset, limit).orElseThrow(() -> new NotFoundException(NO_RUN)));
    }

    @GET
    @Path("coverage")
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", type = SchemaType.ARRAY, implementation = Coverage.class)
    })))
    @APIResponse(responseCode = "400", description = "The format is not one")
    public Response<List<Coverage>> coverage(@QueryParam("format") @NotBlank String format)
    {
        return Response.success(this.report.coverage(termFormat(format)));
    }

    /**
     * @param category {@code same}, {@code snapshot}, {@code variant} or {@code unlinked}: the figure whose terms to list
     */
    @GET
    @Path("coverage/terms")
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = CoveragePage.class)
    })))
    @APIResponse(responseCode = "400", description = "The format, vocabulary or category is not one, or the offset or limit is out of bounds")
    public Response<CoveragePage> covered(
        @QueryParam("format") @NotBlank String format,
        @QueryParam("vocabulary") @NotBlank String vocabulary,
        @QueryParam("category") @NotBlank String category,
        @QueryParam("offset") @DefaultValue("0") @Min(0) int offset,
        @QueryParam("limit") @DefaultValue("50") @Min(1) @Max(200) int limit
    ) {
        return Response.success(this.report.covered(termFormat(format), vocabulary(vocabulary), category(category), offset, limit));
    }

    @GET
    @Path("unlinked")
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", type = SchemaType.ARRAY, implementation = Reason.class)
    })))
    @APIResponse(responseCode = "400", description = "The format is not one")
    @APIResponse(responseCode = "404", description = "No reconciliation has run yet")
    public Response<List<Reason>> unlinked(@QueryParam("format") @NotBlank String format)
    {
        return Response.success(this.report.unlinked(termFormat(format)).orElseThrow(() -> new NotFoundException(NO_RUN)));
    }

    @GET
    @Path("unlinked/terms")
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = UnlinkedResponse.class)
    })))
    @APIResponse(responseCode = "400", description = "The format is not one, the reason is blank, or the offset or limit is out of bounds")
    @APIResponse(responseCode = "404", description = "No reconciliation has run yet")
    public Response<UnlinkedResponse> unlinkedTerms(
        @QueryParam("format") @NotBlank String format,
        @QueryParam("reason") @NotBlank String reason,
        @QueryParam("offset") @DefaultValue("0") @Min(0) int offset,
        @QueryParam("limit") @DefaultValue("50") @Min(1) @Max(200) int limit
    ) {
        return Response.success(this.report.unlinked(termFormat(format), reason, offset, limit).orElseThrow(() -> new NotFoundException(NO_RUN)));
    }

    /**
     * @param term a wombat term, or a term linked to one: the graph is its top anchor's
     */
    @GET
    @Path("graph")
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = GraphResponse.class)
    })))
    @APIResponse(responseCode = "400", description = "The format is not one, or the term is blank")
    @APIResponse(responseCode = "404", description = "The term does not match a wombat term")
    public Response<GraphResponse> graph(
        @QueryParam("format") @NotBlank String format,
        @QueryParam("term") @NotBlank String term
    ) {
        return Response.success(this.report.graph(termFormat(format), term).orElseThrow(() -> new NotFoundException(format + " " + term + " does not match a wombat term")));
    }

    @GET
    @Path("history")
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(properties = {
        @SchemaProperty(name = "status", implementation = Status.class),
        @SchemaProperty(name = "payload", implementation = HistoryResponse.class)
    })))
    @APIResponse(responseCode = "400", description = "The offset or limit is out of bounds")
    public Response<HistoryResponse> history(
        @QueryParam("offset") @DefaultValue("0") @Min(0) int offset,
        @QueryParam("limit") @DefaultValue("20") @Min(1) @Max(200) int limit
    ) {
        return Response.success(this.report.history(offset, limit));
    }

    private static TermFormat termFormat(String format)
    {
        return TermFormat.of(format).orElseThrow(() -> new BadRequestException("Unknown term format: " + format));
    }

    private static Vocabulary vocabulary(String prefix)
    {
        try {
            return Vocabulary.of(prefix);
        }
        catch (IllegalArgumentException e) {
            throw new BadRequestException("Not a vocabulary: " + prefix);
        }
    }

    private static Category category(String category)
    {
        try {
            return Category.valueOf(category.toUpperCase(Locale.ROOT));
        }
        catch (IllegalArgumentException e) {
            throw new BadRequestException("Not a coverage category: " + category);
        }
    }
}
