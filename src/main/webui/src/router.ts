import {createRouter, createWebHistory, type RouteRecordRaw} from 'vue-router'
import {hasWritableSecrets, hearsFromWorkers, type Permission} from '@/services/auth/permissions'
import {permissionGuard} from '@/services/auth/guard'
import {loadAppInfo} from '@/services/auth/session'
import {currentWorkspace, namedWorkspaceRoute, workspaceOf, type WorkspacePage} from '@/services/tools/workspace'
import HomeRedirectView from '@/pages/impact/HomeRedirectPage.vue'
import ImpactView from '@/pages/impact/ImpactPage.vue'
import {importQueryServices} from '@/pages/impact/model/useDashboardQuery'
import ApiKeysView from '@/pages/api-keys/ApiKeysPage.vue'
import SignedOutView from '@/pages/system/SignedOutPage.vue'
import ForbiddenView from '@/pages/system/ForbiddenPage.vue'
import UsersView from '@/pages/users/UsersPage.vue'
import WorkspacesView from '@/pages/workspaces/WorkspacesPage.vue'
import WorkspaceView from '@/pages/workspaces/WorkspacePage.vue'
import EnvironmentsView from '@/pages/environments/EnvironmentsPage.vue'
import EnvironmentView from '@/pages/environments/EnvironmentPage.vue'
import ModulesView from '@/pages/modules/ModulesPage.vue'
import SimulationsView from '@/pages/simulations/SimulationsPage.vue'
import NewSimulationView from '@/pages/simulations/NewSimulationPage.vue'
import SimulationView from '@/pages/simulations/SimulationPage.vue'
import ModuleView from '@/pages/modules/ModulePage.vue'
import WorkersView from '@/pages/workers/WorkersPage.vue'
import SecretsView from '@/pages/secrets/SecretsPage.vue'
import EncyclopaediaView from '@/pages/encyclopaedia/EncyclopaediaPage.vue'
import TermTypeView from '@/pages/encyclopaedia/TermTypePage.vue'
import ReconciliationView from '@/pages/encyclopaedia/ReconciliationPage.vue'

declare module 'vue-router' {
    interface RouteMeta {
        permission?: Permission
        public?: boolean
        /** A page of a workspace: its permission is checked there, and it sets the current workspace. */
        workspacePage?: boolean
    }
}

/** The pages of a workspace, mounted at their path for the default workspace and under `/w/:workspace` for the others. */
const workspacePages: RouteRecordRaw[] = [
    {
        path: '/',
        name: 'home',
        component: HomeRedirectView,
        meta: {permission: 'ui.dashboard.read', workspacePage: true},
    },
    {
        path: '/impact/:environment',
        name: 'impact',
        component: ImpactView,
        meta: {permission: 'ui.dashboard.read', workspacePage: true},
        beforeEnter: importQueryServices,
    },
    {
        path: '/environments',
        name: 'environments',
        component: EnvironmentsView,
        meta: {permission: 'ui.environments.read', workspacePage: true},
    },
    {
        // Before `environment`: no environment can be created with the id `new` from the UI
        path: '/environments/new',
        name: 'environment-create',
        component: EnvironmentView,
        meta: {permission: 'ui.environments.manage', workspacePage: true},
    },
    {
        path: '/environments/:id',
        name: 'environment',
        component: EnvironmentView,
        meta: {permission: 'ui.environments.read', workspacePage: true},
    },
    {
        path: '/simulations',
        name: 'simulations',
        component: SimulationsView,
        meta: {permission: 'ui.simulations.read', workspacePage: true},
    },
    {
        // Before `simulation`: no simulation can be created with the id `new` from the UI
        path: '/simulations/new',
        name: 'simulation-create',
        component: NewSimulationView,
        meta: {permission: 'ui.simulations.manage', workspacePage: true},
    },
    {
        path: '/simulations/:id',
        name: 'simulation',
        component: SimulationView,
        meta: {permission: 'ui.simulations.read', workspacePage: true},
    },
]

function inNamedWorkspace(route: RouteRecordRaw): RouteRecordRaw {
    return {
        ...route,
        path: route.path === '/' ? '/w/:workspace' : `/w/:workspace${route.path}`,
        name: namedWorkspaceRoute(route.name as WorkspacePage),
    } as RouteRecordRaw
}

export const routes: RouteRecordRaw[] = [
    ...workspacePages,
    ...workspacePages.map(inNamedWorkspace),
    {
        path: '/w/:workspace/settings',
        name: 'workspace-settings',
        component: WorkspaceView,
        meta: {permission: 'api.workspace.manage', workspacePage: true},
    },
    {
        path: '/encyclopaedia',
        name: 'encyclopaedia',
        component: EncyclopaediaView,
        meta: {permission: 'ui.encyclopaedia.read'},
    },
    {
        path: '/encyclopaedia/reconciliation',
        name: 'encyclopaedia-reconciliation',
        component: ReconciliationView,
        meta: {permission: 'ui.encyclopaedia.read'},
    },
    {
        path: '/encyclopaedia/:format',
        name: 'encyclopaedia-type',
        component: TermTypeView,
        meta: {permission: 'ui.encyclopaedia.read'},
    },
    {
        path: '/modules',
        name: 'modules',
        component: ModulesView,
        meta: {permission: 'ui.modules.read'},
    },
    {
        path: '/modules/:type',
        name: 'module',
        component: ModuleView,
        meta: {permission: 'ui.modules.read'},
    },
    {
        path: '/workers',
        name: 'workers',
        component: WorkersView,
        meta: {permission: 'ui.workers.read'},
        beforeEnter: async () => hearsFromWorkers(await loadAppInfo()) || {name: 'home'},
    },
    {
        path: '/secrets',
        name: 'secrets',
        component: SecretsView,
        meta: {permission: 'ui.secrets.manage'},
        beforeEnter: async () => hasWritableSecrets(await loadAppInfo()) || {name: 'home'},
    },
    {
        path: '/workspaces',
        name: 'workspaces',
        component: WorkspacesView,
        meta: {permission: 'ui.workspaces.manage'},
    },
    {
        path: '/users',
        name: 'users',
        component: UsersView,
        meta: {permission: 'ui.users.read'},
    },
    {
        path: '/api-keys',
        name: 'api-keys',
        component: ApiKeysView,
        meta: {permission: 'ui.apikeys.manage'},
    },
    {
        path: '/signed-out',
        name: 'signed-out',
        component: SignedOutView,
        meta: {public: true},
    },
    {
        path: '/forbidden',
        name: 'forbidden',
        component: ForbiddenView,
        meta: {public: true},
    },
    {
        path: '/:pathMatch(.*)*',
        redirect: to => ({name: 'home', query: to.query}),
    },
]

export const router = createRouter({
    history: createWebHistory(),
    routes,
})

router.beforeEach(permissionGuard(async () => (await loadAppInfo()).user))
router.afterEach(to => {
    if (to.meta.workspacePage) currentWorkspace.value = workspaceOf(to)
})
