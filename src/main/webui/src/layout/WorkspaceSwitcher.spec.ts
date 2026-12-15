import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import WorkspaceSwitcher from './WorkspaceSwitcher.vue'
import { currentWorkspace } from '@/services/tools/workspace'

const session = vi.hoisted(() => ({
  setPermissions: (_permissions: string[]): void => {},
  setWorkspaces: (_workspaces: { id: string; permissions: string[] }[]): void => {},
}))
const api = vi.hoisted(() => ({ fetchWorkspacePage: vi.fn(), fetchWorkspace: vi.fn() }))

vi.mock('@/services/auth/session', async () => {
  const { readonly, ref } = await import('vue')
  const appInfo = ref<unknown>(null)
  session.setPermissions = permissions => {
    appInfo.value = { auth: { enabled: true }, user: { authenticated: true, name: 'someone', roles: [], permissions }, ui: { maxDateRange: { millis: 0, label: '' } } }
  }
  session.setWorkspaces = workspaces => {
    const current = appInfo.value as { user: Record<string, unknown> }
    appInfo.value = { ...current, user: { ...current.user, workspaces } }
  }
  return { useAppInfo: () => ({ appInfo: readonly(appInfo) }), loadAppInfo: vi.fn() }
})
vi.mock('@/services/api/workspaces', () => api)

const KANGAROO = { id: 'kangaroo', name: 'Team Kangaroo', icon: '🦘', environmentCount: 1, simulationCount: 0 }
const PLATFORM = { id: 'platform', name: 'Platform', environmentCount: 0, simulationCount: 0 }

let wrapper: VueWrapper
let router: Router

async function render(permissions: string[], path: string, workspace: string | null = null): Promise<void> {
  session.setPermissions(permissions)
  currentWorkspace.value = workspace
  api.fetchWorkspacePage.mockResolvedValue({ rows: [KANGAROO, PLATFORM], total: 2 })
  api.fetchWorkspace.mockResolvedValue(KANGAROO)
  const page = { template: '<div />' }
  router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'home', component: page },
      { path: '/w/:workspace', name: 'w-home', component: page },
      { path: '/environments', name: 'environments', component: page },
      { path: '/environments/:id', name: 'environment', component: page },
      { path: '/w/:workspace/environments', name: 'w-environments', component: page },
      { path: '/w/:workspace/environments/:id', name: 'w-environment', component: page },
      { path: '/workspaces', name: 'workspaces', component: page },
      { path: '/w/:workspace/settings', name: 'workspace-settings', component: page },
    ],
  })
  await router.push(path)
  wrapper = mount(WorkspaceSwitcher, { global: { plugins: [router] } })
  await flushPromises()
}

async function openMenu(): Promise<void> {
  await wrapper.find('#workspaceSwitcher').trigger('click')
  await flushPromises()
}

afterEach(() => {
  wrapper.unmount()
  currentWorkspace.value = null
})

describe('WorkspaceSwitcher', () => {
  it('lists the default workspace, current here, then the user\'s, and lets admins manage them', async () => {
    await render(['ui.dashboard.read', 'ui.workspaces.manage'], '/')

    expect(wrapper.find('h1').text()).toContain('Wombat')
    await openMenu()

    expect(wrapper.findAll('.workspace-item .workspace-name').map(item => item.text())).toEqual(['Default workspace', 'Team Kangaroo', 'Platform'])
    expect(wrapper.findAll('.workspace-item')[0].find('.workspace-current').exists()).toBe(true)
    expect(wrapper.findAll('.workspace-badge').map(badge => badge.text())).toEqual(['🦘', 'P'])
    expect(wrapper.find('.workspace-manage').attributes('href')).toBe('/workspaces')
  })

  it('names the current workspace in the title, and hides what the user cannot enter or manage', async () => {
    await render(['ui.apikeys.manage'], '/w/kangaroo', 'kangaroo')

    expect(wrapper.find('h1').text()).toContain('Team Kangaroo')
    expect(wrapper.find('h1 .workspace-badge').text()).toBe('🦘')
    await openMenu()

    expect(wrapper.findAll('.workspace-item .workspace-name').map(item => item.text())).toEqual(['Team Kangaroo', 'Platform'])
    expect(wrapper.find('.workspace-manage').exists()).toBe(false)
  })

  it('keeps the section when switching: an environment\'s page leads to the other workspace\'s environments', async () => {
    await render(['ui.dashboard.read'], '/environments/prod')
    await openMenu()

    await wrapper.findAll('.workspace-item')[1].trigger('click')
    await flushPromises()

    expect(router.currentRoute.value.fullPath).toBe('/w/kangaroo/environments')
  })

  it('leads the current workspace\'s admins to its settings, and names it in the tab title', async () => {
    session.setPermissions(['ui.dashboard.read'])
    await render(['ui.dashboard.read'], '/w/kangaroo', 'kangaroo')
    expect(document.title).toBe('Wombat — Team Kangaroo')
    await openMenu()
    expect(wrapper.findAll('.workspace-manage').map(link => link.text())).toEqual([])

    wrapper.unmount()
    await render(['ui.dashboard.read'], '/w/kangaroo', 'kangaroo')
    session.setWorkspaces([{ id: 'kangaroo', permissions: ['api.workspace.manage'] }])
    await flushPromises()
    await openMenu()
    expect(wrapper.find('.workspace-manage').attributes('href')).toBe('/w/kangaroo/settings')

    currentWorkspace.value = null
    await flushPromises()
    expect(document.title).toBe('Wombat — Environmental Impact')
  })

  it('tells there are more workspaces than shown', async () => {
    await render(['ui.dashboard.read'], '/')
    api.fetchWorkspacePage.mockResolvedValue({ rows: [KANGAROO, PLATFORM], total: 25 })
    await openMenu()

    expect(wrapper.find('.workspace-hint').text()).toBe('Refine the search to see the 23 others.')
  })
})
