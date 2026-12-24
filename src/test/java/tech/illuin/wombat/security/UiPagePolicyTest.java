package tech.illuin.wombat.security;

import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.vertx.http.runtime.security.HttpSecurityPolicy;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;
import org.junit.jupiter.api.Test;

import java.security.Permission;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UiPagePolicyTest
{
    @Test
    void requiredFor_mapsSpaPathsToTheirPermissions()
    {
        assertEquals(tech.illuin.wombat.security.Permission.UI_DASHBOARD_READ, UiPagePolicy.requiredFor("/"));
        assertEquals(tech.illuin.wombat.security.Permission.UI_DASHBOARD_READ, UiPagePolicy.requiredFor("/impact/test"));
        assertEquals(tech.illuin.wombat.security.Permission.UI_USERS_READ, UiPagePolicy.requiredFor("/users"));
        assertEquals(tech.illuin.wombat.security.Permission.UI_USERS_READ, UiPagePolicy.requiredFor("/users/123"));
        assertEquals(tech.illuin.wombat.security.Permission.UI_APIKEYS_MANAGE, UiPagePolicy.requiredFor("/api-keys"));
        assertEquals(tech.illuin.wombat.security.Permission.UI_APIKEYS_MANAGE, UiPagePolicy.requiredFor("/api-keys/settings"));
        assertEquals(tech.illuin.wombat.security.Permission.UI_ENVIRONMENTS_READ, UiPagePolicy.requiredFor("/environments"));
        assertEquals(tech.illuin.wombat.security.Permission.UI_ENVIRONMENTS_READ, UiPagePolicy.requiredFor("/environments/preprod"));
        assertEquals(tech.illuin.wombat.security.Permission.UI_ENVIRONMENTS_MANAGE, UiPagePolicy.requiredFor("/environments/new"));
        assertEquals(tech.illuin.wombat.security.Permission.UI_MODULES_READ, UiPagePolicy.requiredFor("/modules"));
        assertEquals(tech.illuin.wombat.security.Permission.UI_WORKERS_READ, UiPagePolicy.requiredFor("/workers"));
        assertEquals(tech.illuin.wombat.security.Permission.UI_SECRETS_MANAGE, UiPagePolicy.requiredFor("/secrets"));
        assertEquals(tech.illuin.wombat.security.Permission.UI_MODULES_READ, UiPagePolicy.requiredFor("/modules/tech.illuin.wombat-module.llm-static"));
        assertEquals(tech.illuin.wombat.security.Permission.UI_SIMULATIONS_READ, UiPagePolicy.requiredFor("/simulations"));
        assertEquals(tech.illuin.wombat.security.Permission.UI_SIMULATIONS_READ, UiPagePolicy.requiredFor("/simulations/what-if"));
        assertEquals(tech.illuin.wombat.security.Permission.UI_SIMULATIONS_MANAGE, UiPagePolicy.requiredFor("/simulations/new"));
        assertEquals(tech.illuin.wombat.security.Permission.UI_ENCYCLOPAEDIA_READ, UiPagePolicy.requiredFor("/encyclopaedia"));
        assertEquals(tech.illuin.wombat.security.Permission.UI_ENCYCLOPAEDIA_READ, UiPagePolicy.requiredFor("/encyclopaedia/model-id"));
    }

    @Test
    void workspacePage_isCheckedInItsWorkspace()
    {
        assertEquals(Optional.of(new UiPagePolicy.WorkspacePage("team-a", tech.illuin.wombat.security.Permission.UI_DASHBOARD_READ)), UiPagePolicy.workspacePage("/w/team-a"));
        assertEquals(Optional.of(new UiPagePolicy.WorkspacePage("team-a", tech.illuin.wombat.security.Permission.UI_DASHBOARD_READ)), UiPagePolicy.workspacePage("/w/team-a/impact/prod"));
        assertEquals(Optional.of(new UiPagePolicy.WorkspacePage("team-a", tech.illuin.wombat.security.Permission.UI_ENVIRONMENTS_MANAGE)), UiPagePolicy.workspacePage("/w/team-a/environments/new"));
        assertEquals(Optional.of(new UiPagePolicy.WorkspacePage("team-a", tech.illuin.wombat.security.Permission.API_WORKSPACE_MANAGE)), UiPagePolicy.workspacePage("/w/team-a/settings"));
        assertEquals(Optional.empty(), UiPagePolicy.workspacePage("/environments"));
        assertEquals(Optional.empty(), UiPagePolicy.workspacePage("/w/"));
        assertEquals(tech.illuin.wombat.security.Permission.UI_WORKSPACES_MANAGE, UiPagePolicy.requiredFor("/workspaces"));
    }

    @Test
    void checkPermission_appliesAccessPolicyBeforeUiPermission()
    {
        AuthProperties properties = mock(AuthProperties.class);
        AccessPolicy accessPolicy = mock(AccessPolicy.class);
        SecurityIdentity identity = mock(SecurityIdentity.class);
        RoutingContext request = mock(RoutingContext.class);
        HttpSecurityPolicy.AuthorizationRequestContext requestContext = mock(HttpSecurityPolicy.AuthorizationRequestContext.class);
        when(properties.enabled()).thenReturn(true);
        when(request.normalizedPath()).thenReturn("/users");
        when(accessPolicy.check(identity)).thenReturn(HttpSecurityPolicy.CheckResult.DENY);

        UiPagePolicy policy = new UiPagePolicy(accessPolicy, properties);
        HttpSecurityPolicy.CheckResult result = policy.checkPermission(
            request,
            Uni.createFrom().item(identity),
            requestContext
        ).await().indefinitely();

        assertEquals(HttpSecurityPolicy.CheckResult.DENY, result);
        verify(identity, never()).checkPermission(any(Permission.class));
        verify(accessPolicy).check(identity);
    }

    @Test
    void checkPermission_checksPagePermissionWhenAccessPolicyAllows()
    {
        AuthProperties properties = mock(AuthProperties.class);
        AccessPolicy accessPolicy = mock(AccessPolicy.class);
        SecurityIdentity identity = mock(SecurityIdentity.class);
        RoutingContext request = mock(RoutingContext.class);
        HttpSecurityPolicy.AuthorizationRequestContext requestContext = mock(HttpSecurityPolicy.AuthorizationRequestContext.class);
        when(properties.enabled()).thenReturn(true);
        when(request.normalizedPath()).thenReturn("/impact/test");
        when(accessPolicy.check(identity)).thenReturn(HttpSecurityPolicy.CheckResult.PERMIT);
        when(identity.checkPermission(any(Permission.class))).thenReturn(Uni.createFrom().item(true));

        UiPagePolicy policy = new UiPagePolicy(accessPolicy, properties);
        HttpSecurityPolicy.CheckResult result = policy.checkPermission(
            request,
            Uni.createFrom().item(identity),
            requestContext
        ).await().indefinitely();

        assertEquals(HttpSecurityPolicy.CheckResult.PERMIT, result);
        verify(accessPolicy).check(identity);
        verify(identity).checkPermission(any(Permission.class));
    }
}
