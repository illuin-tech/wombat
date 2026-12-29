package tech.illuin.wombat.security;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoleTest
{
    @Test
    void admin_holdsEveryPermission()
    {
        assertEquals(EnumSet.allOf(Permission.class), Role.ADMIN.permissions());
        assertFalse(Permission.API_USER_READ.grantableToApiKeys());
        assertTrue(Role.ADMIN.permissions().contains(Permission.API_SECRET_MANAGE));
        assertFalse(Role.USER.permissions().contains(Permission.API_SECRET_MANAGE));
        assertFalse(Role.API_KEY_MANAGER.permissions().contains(Permission.API_SECRET_MANAGE));
        assertFalse(Permission.API_SECRET_MANAGE.grantableToApiKeys());
        assertFalse(Role.USER.permissions().contains(Permission.UI_SECRETS_MANAGE));
        assertFalse(Role.API_KEY_MANAGER.permissions().contains(Permission.UI_SECRETS_MANAGE));
        assertFalse(Permission.UI_SECRETS_MANAGE.grantableToApiKeys());
        assertFalse(Role.USER.permissions().contains(Permission.API_SECRET_READ));
        assertFalse(Role.USER.permissions().contains(Permission.UI_ENVIRONMENTS_MANAGE));
        assertFalse(Permission.API_SECRET_READ.grantableToApiKeys());
        assertFalse(Role.USER.permissions().contains(Permission.API_MODULE_MANAGE));
        assertFalse(Role.USER.permissions().contains(Permission.UI_MODULES_MANAGE));
        assertTrue(Permission.API_MODULE_MANAGE.grantableToApiKeys());
        assertFalse(Role.USER.permissions().contains(Permission.API_SIMULATION_WRITE));
        assertFalse(Role.USER.permissions().contains(Permission.UI_SIMULATIONS_MANAGE));
        assertTrue(Permission.API_SIMULATION_WRITE.grantableToApiKeys());
        assertTrue(Permission.API_WORKER_READ.grantableToApiKeys());
    }

    @Test
    void users_readTheReportAndManageTheirOwnKeys()
    {
        assertEquals(
            EnumSet.of(
                Permission.UI_DASHBOARD_READ, Permission.UI_APIKEYS_MANAGE, Permission.UI_ENVIRONMENTS_READ, Permission.UI_MODULES_READ,
                Permission.UI_SIMULATIONS_READ, Permission.UI_ENCYCLOPAEDIA_READ,
                Permission.API_APIKEY_MANAGE,
                Permission.API_IMPACT_READ, Permission.API_SIMULATION_READ, Permission.API_ENVIRONMENT_READ,
                Permission.API_ASSET_READ, Permission.API_MODULE_READ, Permission.API_TERM_READ, Permission.API_WORKSPACE_READ
            ),
            Role.USER.permissions()
        );
    }

    @Test
    void apiKeyManagers_areUsersWhoAlsoManageEveryKey()
    {
        Set<Permission> expected = EnumSet.copyOf(Role.USER.permissions());
        expected.add(Permission.API_APIKEY_ADMIN);
        assertEquals(expected, Role.API_KEY_MANAGER.permissions());
    }

    @Test
    void everyRole_extendsTheUserRole()
    {
        for (Role role : Role.values())
            assertTrue(role.permissions().containsAll(Role.USER.permissions()), role.value());
    }

    @Test
    void onlyAdminsSpanWorkspaces()
    {
        assertTrue(Role.ADMIN.spansWorkspaces());
        assertFalse(Role.USER.spansWorkspaces());
        assertFalse(Role.API_KEY_MANAGER.spansWorkspaces());
    }

    @Test
    void workspaceUsers_readTheirWorkspace_andItsAdminsAlsoEditIt()
    {
        Set<Permission> read = EnumSet.of(
            Permission.UI_DASHBOARD_READ, Permission.UI_ENVIRONMENTS_READ, Permission.UI_SIMULATIONS_READ,
            Permission.API_IMPACT_READ, Permission.API_SIMULATION_READ, Permission.API_ENVIRONMENT_READ, Permission.API_ASSET_READ,
            Permission.API_WORKSPACE_READ
        );
        Set<Permission> edit = EnumSet.copyOf(read);
        edit.addAll(EnumSet.of(
            Permission.UI_ENVIRONMENTS_MANAGE, Permission.UI_SIMULATIONS_MANAGE,
            Permission.API_ENVIRONMENT_WRITE, Permission.API_ASSET_WRITE, Permission.API_SIMULATION_WRITE, Permission.API_WORKSPACE_MANAGE
        ));

        assertEquals(read, WorkspaceRole.USER.permissions());
        assertEquals(edit, WorkspaceRole.ADMIN.permissions());
    }
}
