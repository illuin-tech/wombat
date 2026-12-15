package tech.illuin.wombat.security;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

import static tech.illuin.wombat.security.Permission.*;

public enum Role
{
    ADMIN("admin", EnumSet.allOf(Permission.class), true),
    USER("user", Base.PERMISSIONS, false),
    API_KEY_MANAGER("api-key-manager", Base.with(API_APIKEY_ADMIN), false),
    ;

    private final String value;
    private final Set<Permission> permissions;
    private final boolean spansWorkspaces;

    Role(String value, Set<Permission> permissions, boolean spansWorkspaces)
    {
        this.value = value;
        this.permissions = permissions;
        this.spansWorkspaces = spansWorkspaces;
    }

    public String value()
    {
        return this.value;
    }

    /** Held in the instance and its default workspace, and in every workspace when the role {@link #spansWorkspaces()}. */
    public Set<Permission> permissions()
    {
        return this.permissions;
    }

    public boolean spansWorkspaces()
    {
        return this.spansWorkspaces;
    }

    public static Optional<Role> fromValue(String value)
    {
        return Arrays.stream(values())
            .filter(role -> role.value.equals(value))
            .findFirst();
    }

    public static Set<Permission> permissionsOf(Collection<Role> roles)
    {
        Set<Permission> permissions = EnumSet.noneOf(Permission.class);
        roles.forEach(role -> permissions.addAll(role.permissions));
        return permissions;
    }

    /**
     * The instance pages a member of any workspace uses, e.g. the modules that asset forms are built from.
     */
    public static Set<Permission> memberPermissions()
    {
        return Base.INSTANCE;
    }

    /* Every role extends the user role: it reads the report and manages its own API keys. A holder class, since an enum
       constant cannot read another one while the enum is being initialized. */
    static final class Base
    {
        /** Instance-wide: what every user, or member of a workspace, reads and manages for themselves. */
        static final Set<Permission> INSTANCE = Collections.unmodifiableSet(EnumSet.of(
            UI_APIKEYS_MANAGE,
            UI_MODULES_READ,
            UI_ENCYCLOPAEDIA_READ,
            API_APIKEY_MANAGE,
            API_MODULE_READ,
            API_TERM_READ,
            API_WORKSPACE_READ
        ));
        /** Held in a workspace: its report, environments and simulations, read only. */
        static final Set<Permission> WORKSPACE = Collections.unmodifiableSet(EnumSet.of(
            UI_DASHBOARD_READ,
            UI_ENVIRONMENTS_READ,
            UI_SIMULATIONS_READ,
            API_IMPACT_READ,
            API_SIMULATION_READ,
            API_ENVIRONMENT_READ,
            API_ASSET_READ
        ));
        static final Set<Permission> PERMISSIONS = Collections.unmodifiableSet(union(INSTANCE, WORKSPACE));

        static Set<Permission> with(Permission... extra)
        {
            Set<Permission> permissions = EnumSet.copyOf(PERMISSIONS);
            permissions.addAll(Arrays.asList(extra));
            return Collections.unmodifiableSet(permissions);
        }

        private static Set<Permission> union(Set<Permission> first, Set<Permission> second)
        {
            Set<Permission> permissions = EnumSet.copyOf(first);
            permissions.addAll(second);
            return permissions;
        }
    }
}
