package tech.illuin.wombat.endpoint;

import io.quarkus.security.identity.SecurityIdentity;
import tech.illuin.wombat.security.AuthProperties;
import tech.illuin.wombat.security.Caller;
import tech.illuin.wombat.security.Grants;
import tech.illuin.wombat.security.IdentityClaims;
import tech.illuin.wombat.security.Permission;
import tech.illuin.wombat.security.Role;
import tech.illuin.wombat.security.WorkspacePermission;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

public record CurrentUser(
    boolean authenticated,
    String name,
    /** URL of the identity provider's {@code picture} claim, when it sends one. */
    String picture,
    List<String> roles,
    /** Held in the instance and its default workspace. */
    List<String> permissions,
    /** Held in every named workspace, e.g. by admins. */
    List<String> everyWorkspace,
    /** Held in each named workspace the user is a member of. */
    List<WorkspacePermissions> workspaces
)
{
    static final CurrentUser ANONYMOUS = new CurrentUser(false, null, null, List.of(), List.of(), List.of(), List.of());

    public static CurrentUser from(SecurityIdentity identity, AuthProperties properties)
    {
        if (identity == null || (identity.isAnonymous() && properties.enabled()))
            return ANONYMOUS;

        boolean authenticated = !identity.isAnonymous();
        Grants grants = Caller.grants(identity);
        return new CurrentUser(
            authenticated,
            authenticated ? name(identity, properties.displayNameClaims()) : null,
            authenticated ? IdentityClaims.string(identity, "picture").orElse(null) : null,
            Caller.roles(identity).stream().sorted().map(Role::value).toList(),
            Caller.permissions(identity).stream().map(Permission::value).sorted().toList(),
            values(grants.workspaces().stream().filter(WorkspacePermission::isInEvery).map(WorkspacePermission::permission).collect(Collectors.toSet())),
            grants.workspaces().stream()
                .filter(permission -> !permission.isInEvery())
                .collect(Collectors.groupingBy(WorkspacePermission::workspace, TreeMap::new, Collectors.mapping(WorkspacePermission::permission, Collectors.toSet())))
                .entrySet().stream()
                .map(entry -> new WorkspacePermissions(entry.getKey(), values(entry.getValue())))
                .toList()
        );
    }

    public boolean canManageApiKeys()
    {
        return this.permissions.contains(Permission.UI_APIKEYS_MANAGE.value());
    }

    public boolean canViewUsers()
    {
        return this.permissions.contains(Permission.UI_USERS_READ.value());
    }

    private static List<String> values(Set<Permission> permissions)
    {
        return permissions.stream().map(Permission::value).sorted().toList();
    }

    private static String name(SecurityIdentity identity, List<String> displayNameClaims)
    {
        return displayNameClaims.stream()
            .map(claim -> IdentityClaims.string(identity, claim))
            .flatMap(Optional::stream)
            .findFirst()
            .orElseGet(() -> identity.getPrincipal() == null ? null : identity.getPrincipal().getName());
    }

    public record WorkspacePermissions(String id, List<String> permissions) {}
}
