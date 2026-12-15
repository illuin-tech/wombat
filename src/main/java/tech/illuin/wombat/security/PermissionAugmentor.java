package tech.illuin.wombat.security;

import io.quarkus.security.identity.AuthenticationRequestContext;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.identity.SecurityIdentityAugmentor;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import tech.illuin.wombat.security.user.RoleGrantService;
import tech.illuin.wombat.security.user.UserActivity;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@ApplicationScoped
public class PermissionAugmentor implements SecurityIdentityAugmentor
{
    private final AuthProperties properties;
    private final RoleMapping roleMapping;
    private final UserActivity userActivity;
    private final RoleGrantService roleGrants;

    public PermissionAugmentor(AuthProperties properties, RoleMapping roleMapping, UserActivity userActivity, RoleGrantService roleGrants)
    {
        this.roleGrants = roleGrants;
        this.properties = properties;
        this.roleMapping = roleMapping;
        this.userActivity = userActivity;
    }

    @Override
    public Uni<SecurityIdentity> augment(SecurityIdentity identity, AuthenticationRequestContext context)
    {
        if (identity.isAnonymous())
        {
            if (this.properties.enabled())
                return Uni.createFrom().item(identity);
            return Uni.createFrom().item(withGrants(identity, EnumSet.allOf(Role.class), Grants.of(EnumSet.allOf(Role.class), Map.of())));
        }

        // ApiKeyIdentityProvider already gave the key its permissions
        if (Caller.isApiKey(identity))
            return Uni.createFrom().item(identity);

        Set<Role> mapped = this.roleMapping.map(identity);
        Caller caller = Caller.from(identity, this.properties, mapped);
        boolean recordActivity = this.userActivity.isDue(caller);
        if (!recordActivity && !this.roleGrants.isStale())
            return Uni.createFrom().item(this.withGrantedRoles(identity, caller));

        return context.runBlocking(() -> {
            this.roleGrants.reloadIfStale();
            if (recordActivity)
                this.userActivity.record(caller);
            return this.withGrantedRoles(identity, caller);
        });
    }

    /* Mapped roles plus those granted in Wombat: users are recorded with the mapped ones only, so the users page can tell them apart. */
    private SecurityIdentity withGrantedRoles(SecurityIdentity identity, Caller caller)
    {
        Set<Role> roles = EnumSet.noneOf(Role.class);
        roles.addAll(caller.roles());
        roles.addAll(this.roleGrants.of(caller.issuer(), caller.subject()));
        return withGrants(identity, roles, Grants.of(roles, this.roleGrants.workspacesOf(caller.issuer(), caller.subject())));
    }

    private static SecurityIdentity withGrants(SecurityIdentity identity, Set<Role> roles, Grants grants)
    {
        Set<Permission> permissions = grants.identityPermissions();
        return QuarkusSecurityIdentity.builder(identity)
            .addAttribute(Caller.ROLES_ATTRIBUTE, roles)
            .addAttribute(Caller.PERMISSIONS_ATTRIBUTE, permissions)
            .addAttribute(Caller.GRANTS_ATTRIBUTE, grants)
            .addPermissionsAsString(values(permissions))
            .build();
    }

    private static Set<String> values(Set<Permission> permissions)
    {
        return permissions.stream().map(Permission::value).collect(Collectors.toSet());
    }
}
