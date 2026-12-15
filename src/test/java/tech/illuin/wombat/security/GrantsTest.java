package tech.illuin.wombat.security;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tech.illuin.wombat.security.Permission.*;

class GrantsTest
{
    @Test
    void globalRoles_holdInTheDefaultWorkspace_andOnlyAdminsInEveryWorkspace()
    {
        Grants user = Grants.of(Set.of(Role.USER), Map.of());
        assertTrue(user.allows(API_ENVIRONMENT_READ, null));
        assertFalse(user.allows(API_ENVIRONMENT_READ, "team-a"));
        assertFalse(user.spansWorkspaces());

        Grants admin = Grants.of(Set.of(Role.ADMIN), Map.of());
        assertTrue(admin.allows(API_ENVIRONMENT_WRITE, "team-a"));
        assertTrue(admin.spansWorkspaces());
        assertEquals(Set.of(), admin.memberOf());
    }

    @Test
    void workspaceRoles_holdInTheirWorkspaceOnly()
    {
        Grants member = Grants.of(Set.of(), Map.of("team-a", WorkspaceRole.USER, "team-b", WorkspaceRole.ADMIN));

        assertTrue(member.allows(API_ENVIRONMENT_READ, "team-a"));
        assertFalse(member.allows(API_ENVIRONMENT_WRITE, "team-a"));
        assertTrue(member.allows(API_ENVIRONMENT_WRITE, "team-b"));
        assertTrue(member.allows(API_WORKSPACE_MANAGE, "team-b"));
        assertFalse(member.allows(API_ENVIRONMENT_READ, "team-c"));
        assertFalse(member.allows(API_ENVIRONMENT_READ, null));
        assertEquals(Set.of("team-a", "team-b"), member.memberOf());
    }

    /* What @PermissionsAllowed checks by name: a workspace admin never holds a write there, e.g. to push as a worker */
    @Test
    void identityPermissions_addTheInstancePagesForMembers_only()
    {
        Set<Permission> workspaceAdmin = Grants.of(Set.of(), Map.of("team-a", WorkspaceRole.ADMIN)).identityPermissions();

        assertEquals(Role.memberPermissions(), workspaceAdmin);
        assertFalse(workspaceAdmin.contains(API_ENVIRONMENT_WRITE));
        assertEquals(Set.of(), Grants.NONE.identityPermissions());
        assertEquals(Role.USER.permissions(), Grants.of(Set.of(Role.USER), Map.of()).identityPermissions());
    }

    @Test
    void narrow_keepsOnlyThosePermissions_everywhere()
    {
        Grants narrowed = Grants.of(Set.of(Role.ADMIN), Map.of("team-a", WorkspaceRole.ADMIN)).narrow(Set.of(API_ENVIRONMENT_READ));

        assertTrue(narrowed.allows(API_ENVIRONMENT_READ, null));
        assertTrue(narrowed.allows(API_ENVIRONMENT_READ, "team-z"));
        assertFalse(narrowed.allows(API_ENVIRONMENT_WRITE, "team-a"));
        assertEquals(EnumSet.of(API_ENVIRONMENT_READ), narrowed.held());
    }
}
