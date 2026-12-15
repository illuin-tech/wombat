package tech.illuin.wombat.security;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

import static tech.illuin.wombat.security.Permission.*;

/**
 * A role held on the environments and simulations of one workspace, granted by an admin.
 */
public enum WorkspaceRole
{
    USER("user", Members.READ),
    ADMIN("admin", Members.with(UI_ENVIRONMENTS_MANAGE, UI_SIMULATIONS_MANAGE, API_ENVIRONMENT_WRITE, API_ASSET_WRITE, API_SIMULATION_WRITE, API_WORKSPACE_MANAGE)),
    ;

    private final String value;
    private final Set<Permission> permissions;

    WorkspaceRole(String value, Set<Permission> permissions)
    {
        this.value = value;
        this.permissions = permissions;
    }

    public String value()
    {
        return this.value;
    }

    /** Held in the workspace only: {@link Permission#API_WORKSPACE_MANAGE} there edits its name, description and icon. */
    public Set<Permission> permissions()
    {
        return this.permissions;
    }

    public static Optional<WorkspaceRole> fromValue(String value)
    {
        return Arrays.stream(values())
            .filter(role -> role.value.equals(value))
            .findFirst();
    }

    /* A holder class, since an enum constant cannot read another one while the enum is being initialized. */
    private static final class Members
    {
        static final Set<Permission> READ = Collections.unmodifiableSet(union(Role.Base.WORKSPACE, API_WORKSPACE_READ));

        static Set<Permission> with(Permission... extra)
        {
            return Collections.unmodifiableSet(union(READ, extra));
        }

        private static Set<Permission> union(Set<Permission> base, Permission... extra)
        {
            Set<Permission> permissions = EnumSet.copyOf(base);
            permissions.addAll(Arrays.asList(extra));
            return permissions;
        }
    }
}
