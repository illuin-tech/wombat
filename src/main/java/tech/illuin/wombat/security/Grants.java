package tech.illuin.wombat.security;

import java.util.Collection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * What a caller may do, and where: {@code instance} holds in the instance and its default workspace, {@code workspaces}
 * in named workspaces, one or every one.
 */
public record Grants(
    Set<Permission> instance,
    Set<WorkspacePermission> workspaces
)
{
    public static final Grants NONE = new Grants(Set.of(), Set.of());

    public Grants
    {
        instance = Set.copyOf(instance);
        workspaces = Set.copyOf(workspaces);
    }

    /**
     * The global roles hold in the instance and its default workspace, and those spanning workspaces in every workspace too.
     */
    public static Grants of(Collection<Role> roles, Map<String, WorkspaceRole> workspaceRoles)
    {
        Set<WorkspacePermission> workspaces = new HashSet<>();
        roles.stream()
            .filter(Role::spansWorkspaces)
            .flatMap(role -> role.permissions().stream())
            .forEach(permission -> workspaces.add(WorkspacePermission.inEvery(permission)));
        workspaceRoles.forEach((workspace, role) -> role.permissions().forEach(permission -> workspaces.add(WorkspacePermission.in(workspace, permission))));
        return new Grants(Role.permissionsOf(roles), workspaces);
    }

    /**
     * @param workspace {@code null} for the default workspace
     */
    public boolean allows(Permission permission, String workspace)
    {
        if (workspace == null)
            return this.instance.contains(permission);
        return this.workspaces.stream().anyMatch(held -> held.permission() == permission && held.appliesTo(workspace));
    }

    /**
     * @return whether {@code permission} is held in a workspace, {@code null} for the default one
     */
    public Predicate<String> allowing(Permission permission)
    {
        return workspace -> this.allows(permission, workspace);
    }

    /**
     * @return the permissions held anywhere
     */
    public Set<Permission> held()
    {
        Set<Permission> held = EnumSet.noneOf(Permission.class);
        held.addAll(this.instance);
        this.workspaces.forEach(permission -> held.add(permission.permission()));
        return held;
    }

    /**
     * @return {@code true} when every named workspace is open to the caller, not only those they are a member of
     */
    public boolean spansWorkspaces()
    {
        return this.workspaces.stream().anyMatch(WorkspacePermission::isInEvery);
    }

    /**
     * @return the named workspaces the caller is a member of
     */
    public Set<String> memberOf()
    {
        return this.workspaces.stream()
            .filter(permission -> !permission.isInEvery())
            .map(WorkspacePermission::workspace)
            .collect(Collectors.toSet());
    }

    /**
     * The permissions {@code @PermissionsAllowed} checks by name: those held in the instance, plus the instance pages that
     * a member of any workspace uses. A workspace's are checked through {@link PermissionInWorkspace}.
     */
    public Set<Permission> identityPermissions()
    {
        Set<Permission> permissions = EnumSet.noneOf(Permission.class);
        permissions.addAll(this.instance);
        if (!this.memberOf().isEmpty())
            permissions.addAll(Role.memberPermissions());
        return permissions;
    }

    /**
     * @return these grants, keeping only {@code permissions} everywhere, e.g. those of an API key
     */
    public Grants narrow(Set<Permission> permissions)
    {
        return new Grants(
            this.instance.stream().filter(permissions::contains).collect(Collectors.toSet()),
            this.workspaces.stream().filter(held -> permissions.contains(held.permission())).collect(Collectors.toSet())
        );
    }
}
