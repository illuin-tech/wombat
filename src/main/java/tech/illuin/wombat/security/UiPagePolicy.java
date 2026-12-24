package tech.illuin.wombat.security;

import io.quarkus.security.StringPermission;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.vertx.http.runtime.security.HttpSecurityPolicy;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.Optional;

@ApplicationScoped
public class UiPagePolicy implements HttpSecurityPolicy
{
    static final String NAME = "wombat-ui-page";
    private static final String WORKSPACE_PREFIX = "/w/";

    private final AccessPolicy accessPolicy;
    private final AuthProperties properties;

    public UiPagePolicy(AccessPolicy accessPolicy, AuthProperties properties)
    {
        this.accessPolicy = accessPolicy;
        this.properties = properties;
    }

    @Override
    public Uni<CheckResult> checkPermission(RoutingContext request, Uni<SecurityIdentity> identity, AuthorizationRequestContext requestContext)
    {
        return identity.flatMap(current -> {
            if (current == null || (this.properties.enabled() && this.accessPolicy.check(current) != CheckResult.PERMIT))
                return Uni.createFrom().item(CheckResult.DENY);

            String path = request.normalizedPath();
            Grants grants = Caller.grants(current);
            Optional<WorkspacePage> page = workspacePage(path);
            if (page.isPresent())
                return Uni.createFrom().item(grants.allows(page.get().permission(), page.get().workspace()) ? CheckResult.PERMIT : CheckResult.DENY);
            /* Home leads to a dashboard the caller reads, maybe only in a workspace */
            if (path.equals("/") && grants.held().contains(Permission.UI_DASHBOARD_READ))
                return Uni.createFrom().item(CheckResult.PERMIT);

            return current.checkPermission(new StringPermission(requiredFor(path).value()))
                .map(allowed -> allowed ? CheckResult.PERMIT : CheckResult.DENY);
        });
    }

    @Override
    public String name()
    {
        return NAME;
    }

    /**
     * A page of a named workspace, {@code /w/<workspace>/<page>}: its permission is checked in that workspace. Its settings
     * page is for those who manage it.
     */
    static Optional<WorkspacePage> workspacePage(String path)
    {
        if (!path.startsWith(WORKSPACE_PREFIX))
            return Optional.empty();
        String[] segments = path.substring(WORKSPACE_PREFIX.length()).split("/", 2);
        if (segments[0].isEmpty())
            return Optional.empty();
        String page = segments.length > 1 ? "/" + segments[1] : "/";
        Permission permission = page.equals("/settings") ? Permission.API_WORKSPACE_MANAGE : requiredFor(page);
        return Optional.of(new WorkspacePage(segments[0], permission));
    }

    static Permission requiredFor(String path)
    {
        if (path.equals("/workspaces") || path.startsWith("/workspaces/"))
            return Permission.UI_WORKSPACES_MANAGE;
        if (path.equals("/users") || path.startsWith("/users/"))
            return Permission.UI_USERS_READ;
        if (path.equals("/api-keys") || path.startsWith("/api-keys/"))
            return Permission.UI_APIKEYS_MANAGE;
        if (path.equals("/environments/new"))
            return Permission.UI_ENVIRONMENTS_MANAGE;
        if (path.equals("/environments") || path.startsWith("/environments/"))
            return Permission.UI_ENVIRONMENTS_READ;
        if (path.equals("/workers"))
            return Permission.UI_WORKERS_READ;
        if (path.equals("/secrets"))
            return Permission.UI_SECRETS_MANAGE;
        if (path.equals("/modules") || path.startsWith("/modules/"))
            return Permission.UI_MODULES_READ;
        if (path.equals("/simulations/new"))
            return Permission.UI_SIMULATIONS_MANAGE;
        if (path.equals("/simulations") || path.startsWith("/simulations/"))
            return Permission.UI_SIMULATIONS_READ;
        if (path.equals("/encyclopaedia") || path.startsWith("/encyclopaedia/"))
            return Permission.UI_ENCYCLOPAEDIA_READ;
        return Permission.UI_DASHBOARD_READ;
    }

    record WorkspacePage(String workspace, Permission permission) {}
}
