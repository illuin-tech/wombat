package tech.illuin.wombat.endpoint;

import io.quarkus.resteasy.reactive.server.EndpointDisabled;
import jakarta.validation.Valid;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.media.SchemaProperty;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import tech.illuin.wombat.engine.context.environment.EnvironmentService;
import tech.illuin.wombat.engine.context.environment.UnknownEnvironmentException;
import tech.illuin.wombat.core.asset.Environment;
import tech.illuin.wombat.core.context.WombatContextProvider;
import tech.illuin.wombat.core.activity.commons.AssetFilter;
import tech.illuin.wombat.core.evaluation.AssetEvaluationFailure;
import tech.illuin.wombat.core.evaluation.EvaluationReport;
import tech.illuin.wombat.core.evaluation.WombatEvaluationException;
import tech.illuin.wombat.core.evaluation.AssetEvaluator;
import tech.illuin.wombat.core.evaluation.impact.commons.AssetImpact;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.activity.kubernetes.NoCPUUsageException;
import tech.illuin.wombat.engine.impact.timeline.ImpactTimeline;
import tech.illuin.wombat.engine.impact.timeline.TimelineStep;
import tech.illuin.wombat.endpoint.response.Response;
import tech.illuin.wombat.endpoint.response.Status;
import tech.illuin.wombat.feature.Feature;
import tech.illuin.wombat.security.Permission;
import tech.illuin.wombat.security.PermissionInWorkspace;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The impact of the environments of the workspace named by {@code workspace}, the default one when absent.
 */
@Path("api/impact")
@EndpointDisabled(name = Feature.Keys.API_READ, stringValue = "false")
@PermissionInWorkspace(Permission.API_IMPACT_READ)
public class ImpactController
{
    public static final String NO_DATA_REASON = "no-data";
    /** Status metadata listing the assets left out of the response because their evaluation failed. */
    public static final String FAILURES_KEY = "failures";

    private final AssetEvaluator assetEvaluator;
    private final WombatContextProvider contextProvider;
    private final EnvironmentService environmentService;

    public ImpactController(AssetEvaluator assetEvaluator, WombatContextProvider contextProvider, EnvironmentService environmentService)
    {
        this.assetEvaluator = assetEvaluator;
        this.contextProvider = contextProvider;
        this.environmentService = environmentService;
    }

    @GET
    @Path("environments")
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(
        responseCode = "200",
        content = @Content(
            mediaType = MediaType.APPLICATION_JSON,
            schema = @Schema(
                properties = {
                    @SchemaProperty(name = "status", implementation = Status.class),
                    @SchemaProperty(name = "payload", type = SchemaType.ARRAY, implementation = Environment.class)
                }
            )
        )
    )
    public Response<List<Environment>> getEnvironments(@QueryParam("workspace") String workspace)
    {
        Set<String> ids = this.environmentService.ids(workspace);
        List<Environment> environments = this.contextProvider.provide().environments().stream()
            .filter(environment -> ids.contains(environment.id()))
            .toList();
        return Response.success(environments);
    }

    @GET
    @Path("environments/{environment}/assets")
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(
        responseCode = "200",
        content = @Content(
            mediaType = MediaType.APPLICATION_JSON,
            schema = @Schema(
                properties = {
                    @SchemaProperty(name = "status", implementation = Status.class),
                    @SchemaProperty(name = "payload", type = SchemaType.ARRAY, implementation = EnvironmentDescription.AssetSummary.class)
                }
            )
        )
    )
    public Response<List<EnvironmentDescription.AssetSummary>> getAssets(@QueryParam("workspace") String workspace, @PathParam("environment") String environment)
    {
        try {
            List<EnvironmentDescription.AssetSummary> assets = this.environment(workspace, environment).assets().stream()
                .map(EnvironmentDescription.AssetSummary::from)
                .toList();
            return Response.success(assets);
        }
        catch (UnknownEnvironmentException e) {
            throw new NotFoundException(e);
        }
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(
        responseCode = "200",
        content = @Content(
            mediaType = MediaType.APPLICATION_JSON,
            schema = @Schema(
                properties = {
                    @SchemaProperty(name = "status", implementation = Status.class),
                    @SchemaProperty(name = "payload", type = SchemaType.ARRAY, implementation = AssetImpactResponse.class)
                }
            )
        )
    )
    public Response<List<AssetImpactResponse>> getImpact(@QueryParam("workspace") String workspace, @Valid ImpactRequest request)
    {
        try {
            TimeRange timeRange = request.sourceTimeRange() == null ? currentMonthTimeRange() : request.sourceTimeRange();
            AssetFilter scope = this.scope(workspace, request.environments());

            EvaluationReport report = this.calculate(timeRange, scope);
            List<AssetImpact> assetImpacts = report.evaluations(AssetImpact.class);

            if (assetImpacts.isEmpty())
                throw noData("No assets matched scope " + scope.environments(), null, report.failures());
            return Response.success(assetImpacts.stream().map(impact -> AssetImpactResponse.from(impact, report)).toList()).set(FAILURES_KEY, report.failures());
        }
        catch (WombatEvaluationException e) {
            throw new InternalServerErrorException(e);
        }
        catch (NoCPUUsageException e) {
            throw noData("No CPU Usage Could be found", e, List.of());
        }
    }

    @POST
    @Path("timeline")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(
        responseCode = "200",
        content = @Content(
            mediaType = MediaType.APPLICATION_JSON,
            schema = @Schema(
                properties = {
                    @SchemaProperty(name = "status", implementation = Status.class),
                    @SchemaProperty(name = "payload", implementation = TimelineResponse.class)
                }
            )
        )
    )
    public Response<TimelineResponse> getTimeline(@QueryParam("workspace") String workspace, @Valid ImpactRequest request)
    {
        try {
            TimeRange sourceTimeRange = request.sourceTimeRange() == null ? currentMonthTimeRange() : request.sourceTimeRange();
            AssetFilter scope = this.scope(workspace, request.environments());
            TimelineStep step = TimelineStep.of(sourceTimeRange);
            TimeRange timelineRange = TimeRange.cloneRescale(sourceTimeRange, Duration.ofMillis(step.millis()));
            EvaluationReport report = this.calculate(timelineRange, scope);
            List<AssetImpact> impacts = report.evaluations(AssetImpact.class);

            if (impacts.isEmpty())
                throw noData("No assets matched scope " + scope.environments(), null, report.failures());
            return Response.success(TimelineResponse.from(ImpactTimeline.of(timelineRange, impacts))).set(FAILURES_KEY, report.failures());
        }
        catch (WombatEvaluationException e) {
            throw new InternalServerErrorException(e);
        }
        catch (NoCPUUsageException e) {
            throw noData("No CPU Usage Could be found", e, List.of());
        }
    }

    private EvaluationReport calculate(TimeRange timeRange, AssetFilter filter) throws NoCPUUsageException, WombatEvaluationException
    {
        try {
            return this.assetEvaluator.report(timeRange, filter);
        }
        catch (WombatEvaluationException e) {
            if (e.getCause() instanceof NoCPUUsageException cause)
                throw cause;
            throw e;
        }
    }

    private static BadRequestException noData(String message, Throwable cause, List<AssetEvaluationFailure> failures)
    {
        return new BadRequestException(
            jakarta.ws.rs.core.Response.status(jakarta.ws.rs.core.Response.Status.BAD_REQUEST)
                .type(MediaType.APPLICATION_JSON)
                .entity(Response.status(message).set("reason", NO_DATA_REASON).set(FAILURES_KEY, failures))
                .build(),
            cause
        );
    }

    /**
     * The workspace's environments, or those requested: one outside the workspace matches no asset, like an unknown one.
     * Never empty, as an empty filter accepts every asset.
     */
    private AssetFilter scope(String workspace, List<ImpactRequest.Environment> environments)
    {
        Set<String> ids = this.environmentService.ids(workspace);
        Set<AssetFilter.Environment> scope = environments.isEmpty()
            ? ids.stream()
                .map(id -> new AssetFilter.Environment(id, Set.of()))
                .collect(Collectors.toSet())
            : environments.stream()
                .filter(environment -> ids.contains(environment.id()))
                .map(ImpactController::environmentScope)
                .collect(Collectors.toSet());
        if (scope.isEmpty())
            throw noData("No environment of the workspace matched the request", null, List.of());
        return new AssetFilter(scope);
    }

    private static AssetFilter.Environment environmentScope(ImpactRequest.Environment environment)
    {
        if (environment.assets() == null)
            return new AssetFilter.Environment(environment.id(), Set.of());

        return new AssetFilter.Environment(environment.id(), environment.assets().stream()
            .map(a -> new AssetFilter.Asset(a.id(), a.serviceIds()))
            .collect(Collectors.toSet()));
    }

    private Environment environment(String workspace, String environmentId) throws UnknownEnvironmentException
    {
        Set<String> ids = this.environmentService.ids(workspace);
        return this.contextProvider.provide().environments().stream()
            .filter(candidate -> candidate.id().equals(environmentId) && ids.contains(environmentId))
            .findFirst()
            .orElseThrow(() -> new UnknownEnvironmentException(environmentId));
    }

    private static TimeRange currentMonthTimeRange()
    {
        ZonedDateTime now = ZonedDateTime.now(ZoneOffset.UTC);
        Instant start = now.withDayOfMonth(1).truncatedTo(ChronoUnit.DAYS).toInstant();
        Instant end = now.plusMonths(1).withDayOfMonth(1).truncatedTo(ChronoUnit.DAYS).toInstant();
        return new TimeRange(start, end);
    }
}
