package tech.illuin.wombat.endpoint;

import io.quarkus.resteasy.reactive.server.EndpointDisabled;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.media.SchemaProperty;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import tech.illuin.wombat.commons.WombatProperties;
import tech.illuin.wombat.endpoint.response.Response;
import tech.illuin.wombat.endpoint.response.Status;
import tech.illuin.wombat.engine.secret.SecretProperties;
import tech.illuin.wombat.feature.Feature;
import tech.illuin.wombat.security.AuthProperties;

import java.util.Locale;

@Path("api/app")
@EndpointDisabled(name = Feature.Keys.UI, stringValue = "false")
public class AppController
{
    private final SecurityIdentity identity;
    private final AuthProperties authProperties;
    private final UIProperties uiProperties;
    private final WombatProperties wombatProperties;
    private final SecretProperties secretProperties;
    private final String version;

    public AppController(
        SecurityIdentity identity,
        AuthProperties authProperties,
        UIProperties uiProperties,
        WombatProperties wombatProperties,
        SecretProperties secretProperties,
        @ConfigProperty(name = "quarkus.application.version", defaultValue = "unknown") String version
    ) {
        this.identity = identity;
        this.authProperties = authProperties;
        this.uiProperties = uiProperties;
        this.wombatProperties = wombatProperties;
        this.secretProperties = secretProperties;
        this.version = version;
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @APIResponse(
        responseCode = "200",
        content = @Content(
            mediaType = MediaType.APPLICATION_JSON,
            schema = @Schema(
                properties = {
                    @SchemaProperty(name = "status", implementation = Status.class),
                    @SchemaProperty(name = "payload", implementation = AppInfo.class)
                }
            )
        )
    )
    public Response<AppInfo> get()
    {
        UIProperties.MaxDateRange maxDateRange = this.uiProperties.maxDateRange();
        boolean anonymous = this.authProperties.enabled() && this.identity.isAnonymous();
        AppInfo info = new AppInfo(
            anonymous ? null : this.version,
            anonymous ? null : this.wombatProperties.mode(),
            anonymous ? null : this.secretProperties.writeMode(),
            new AppInfo.Auth(this.authProperties.enabled()),
            CurrentUser.from(this.identity, this.authProperties),
            new AppInfo.Ui(new AppInfo.MaxDateRange(
                maxDateRange.asDuration().toMillis(),
                maxDateRange.duration() + " " + maxDateRange.unit().name().toLowerCase(Locale.ROOT)
            ))
        );
        return Response.success(info);
    }
}
