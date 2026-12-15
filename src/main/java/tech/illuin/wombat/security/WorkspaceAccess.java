package tech.illuin.wombat.security;

import io.quarkus.security.identity.SecurityIdentity;
import jakarta.ws.rs.container.ResourceInfo;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import org.jboss.resteasy.reactive.RestResponse;
import org.jboss.resteasy.reactive.server.ServerRequestFilter;

import java.util.Optional;

/**
 * Enforces {@link PermissionInWorkspace} with the caller's {@link Grants}, which hold for anonymous callers too when authentication
 * is disabled. {@code @PermissionsAllowed} cannot check them: Quarkus refuses a check built from the request's
 * parameters to anonymous callers.
 * <p>
 * The identity's own permissions hold in the instance and the default workspace only: an endpoint left on a plain
 * {@code @PermissionsAllowed} never opens a named workspace.
 */
public class WorkspaceAccess
{
    public static final String WORKSPACE_PARAMETER = "workspace";

    private final SecurityIdentity identity;

    public WorkspaceAccess(SecurityIdentity identity)
    {
        this.identity = identity;
    }

    @ServerRequestFilter
    public Optional<RestResponse<Void>> check(ResourceInfo resource, UriInfo uri)
    {
        PermissionInWorkspace required = required(resource);
        if (required == null)
            return Optional.empty();

        String workspace = required.pathParameter().isEmpty()
            ? uri.getQueryParameters().getFirst(WORKSPACE_PARAMETER)
            : uri.getPathParameters().getFirst(required.pathParameter());
        if (Caller.grants(this.identity).allows(required.value(), workspace))
            return Optional.empty();
        return Optional.of(RestResponse.status(Response.Status.FORBIDDEN));
    }

    private static PermissionInWorkspace required(ResourceInfo resource)
    {
        if (resource.getResourceMethod() == null)
            return null;
        PermissionInWorkspace onMethod = resource.getResourceMethod().getAnnotation(PermissionInWorkspace.class);
        return onMethod != null ? onMethod : resource.getResourceClass().getAnnotation(PermissionInWorkspace.class);
    }
}
