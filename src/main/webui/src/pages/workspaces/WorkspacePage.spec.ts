import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import { currentWorkspace, currentWorkspaceInfo } from '@/services/tools/workspace'
import WorkspacePage from './WorkspacePage.vue'

const session = vi.hoisted(() => ({ setPermissions: (_permissions: string[]): void => {} }))
const api = vi.hoisted(() => ({
  fetchWorkspace: vi.fn(), updateWorkspace: vi.fn(), deleteWorkspace: vi.fn(), fetchWorkspacePage: vi.fn(),
  fetchMembers: vi.fn(), grantMember: vi.fn(), removeMember: vi.fn(), moveWorkspace: vi.fn(), mergeWorkspace: vi.fn(),
}))
const users = vi.hoisted(() => ({ fetchUserPage: vi.fn() }))

vi.mock('@/services/auth/session', async () => {
  const { readonly, ref } = await import('vue')
  const appInfo = ref<unknown>(null)
  session.setPermissions = permissions => {
    appInfo.value = { auth: { enabled: true }, user: { authenticated: true, name: 'someone', roles: [], permissions, everyWorkspace: permissions }, ui: { maxDateRange: { millis: 0, label: '' } } }
  }
  return { useAppInfo: () => ({ appInfo: readonly(appInfo) }), loadAppInfo: vi.fn() }
})
vi.mock('@/services/api/workspaces', () => api)
vi.mock('@/services/api/users', () => users)

/* Moves and merges need writing environments and simulations where they go */
const ADMIN = ['ui.workspaces.manage', 'api.workspace.manage', 'api.environment.write', 'api.simulation.write']
const ALICE = { userId: 'alice', name: 'Alice Martin', email: 'alice@example.com', role: 'admin', grantedAt: '2026-12-01T00:00:00Z' }
const BOB = { userId: 'bob', name: 'Bob Durand', email: null, role: 'user', grantedAt: '2026-12-02T00:00:00Z' }

let wrapper: VueWrapper
let router: Router

async function render(permissions: string[], counts = { environmentCount: 2, simulationCount: 1 }): Promise<void> {
  session.setPermissions(permissions)
  api.fetchWorkspace.mockResolvedValue({ id: 'kangaroo', name: 'Team Kangaroo', icon: '🦘', description: 'The **kangaroo** team', ...counts })
  api.fetchMembers.mockResolvedValue([ALICE, BOB])
  api.fetchWorkspacePage.mockResolvedValue({ rows: [{ id: 'kangaroo', name: 'Team Kangaroo' }, { id: 'platform', name: 'Platform' }], total: 2 })
  const page = { template: '<div />' }
  router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/workspaces', name: 'workspaces', component: page },
      { path: '/w/:workspace/settings', name: 'workspace-settings', component: WorkspacePage },
      { path: '/w/:workspace/environments', name: 'w-environments', component: page },
      { path: '/w/:workspace/simulations', name: 'w-simulations', component: page },
      { path: '/', name: 'home', component: page },
    ],
  })
  await router.push('/w/kangaroo/settings')
  wrapper = mount(WorkspacePage, { global: { plugins: [router] }, attachTo: document.body })
  await flushPromises()
}

async function pickTarget(name: string, expected: string): Promise<void> {
  const option = [...document.querySelectorAll('.pick-option')].find(label => label.textContent!.includes(name))!
  option.querySelector('input')!.click()
  const typed = document.querySelector<HTMLInputElement>('.move-dialog .confirm-delete-input')!
  typed.value = expected
  typed.dispatchEvent(new Event('input'))
  await flushPromises()
}

afterEach(() => {
  vi.clearAllMocks()
  vi.useRealTimers()
  wrapper.unmount()
  document.body.innerHTML = ''
})

describe('WorkspacePage', () => {
  it('shows the workspace to edit, and what it holds', async () => {
    await render(['ui.workspaces.manage'])

    expect((wrapper.find('.record-name-input').element as HTMLInputElement).value).toBe('Team Kangaroo')
    expect(wrapper.find('.emoji-picker-trigger').text()).toBe('🦘')
    expect(wrapper.find('.record-description').text()).toContain('kangaroo')
    expect(wrapper.findAll('.workspace-kpi').map(card => [card.find('.kpi-label').text(), card.find('.kpi-value').text(), card.attributes('href')])).toEqual([
      ['Environments', '2', '/w/kangaroo/environments'],
      ['Simulations', '1', '/w/kangaroo/simulations'],
    ])
  })

  it('saves an edit, and shows it in the header', async () => {
    api.updateWorkspace.mockImplementation(async (id: string, fields: object) => ({ id, environmentCount: 2, simulationCount: 1, ...fields }))
    await render(['ui.workspaces.manage'])
    vi.useFakeTimers()

    await wrapper.find('.emoji-picker-trigger').trigger('click')
    await wrapper.find('.emoji-picker-option[aria-label="🐨"]').trigger('click')
    await vi.advanceTimersByTimeAsync(1500)

    expect(api.updateWorkspace).toHaveBeenCalledExactlyOnceWith('kangaroo', { name: 'Team Kangaroo', icon: '🐨', description: 'The **kangaroo** team' })
    expect(currentWorkspaceInfo.value?.icon).toBe('🐨')
  })

  it('lets admins delete a workspace once empty only', async () => {
    await render(['ui.workspaces.manage'])
    expect(wrapper.find('.record-delete').attributes('disabled')).toBeDefined()

    wrapper.unmount()
    await render(['ui.workspaces.manage'], { environmentCount: 0, simulationCount: 0 })
    expect(wrapper.find('.record-delete').attributes('disabled')).toBeUndefined()
  })

  it('deletes the workspace, then leaves it for the list of workspaces', async () => {
    api.deleteWorkspace.mockResolvedValue(undefined)
    await render(['ui.workspaces.manage'], { environmentCount: 0, simulationCount: 0 })
    currentWorkspace.value = 'kangaroo'

    await wrapper.find('.record-delete').trigger('click')
    const input = document.querySelector<HTMLInputElement>('.confirm-delete-input')!
    input.value = 'kangaroo'
    input.dispatchEvent(new Event('input'))
    await flushPromises()
    document.querySelector<HTMLButtonElement>('.confirm-delete-submit')!.click()
    await flushPromises()

    expect(api.deleteWorkspace).toHaveBeenCalledExactlyOnceWith('kangaroo')
    expect(router.currentRoute.value.fullPath).toBe('/workspaces')
    expect(currentWorkspace.value).toBeNull()
  })

  it('lists the members, and lets admins change their role or remove them', async () => {
    await render(ADMIN)
    expect(wrapper.findAll('.workspace-member .name').map(cell => cell.text())).toEqual(['Alice Martin alice@example.com', 'Bob Durand'])

    await wrapper.findAll('.member-role')[1].setValue('admin')
    await flushPromises()
    expect(api.grantMember).toHaveBeenCalledExactlyOnceWith('kangaroo', 'bob', 'admin')
    expect(api.fetchMembers).toHaveBeenCalledTimes(2)

    await wrapper.findAll('.member-remove')[0].trigger('click')
    document.querySelector<HTMLButtonElement>('.confirm-dialog-submit')!.click()
    await flushPromises()
    expect(api.removeMember).toHaveBeenCalledExactlyOnceWith('kangaroo', 'alice')
  })

  it('shows the members, read only, to the workspace\'s own admins', async () => {
    await render([])

    expect(wrapper.findAll('.workspace-member td:nth-child(2)').map(cell => cell.text())).toEqual(['Admin', 'User'])
    expect(wrapper.find('.member-role').exists()).toBe(false)
    expect(wrapper.find('.member-remove').exists()).toBe(false)
    expect(wrapper.find('.member-add-open').exists()).toBe(false)
    expect(wrapper.find('.workspace-merge').exists()).toBe(false)
  })

  it('adds a member among the users who signed in and are not members yet', async () => {
    users.fetchUserPage.mockResolvedValue({ rows: [{ id: 'alice', name: 'Alice Martin' }, { id: 'carol', name: 'Carol Petit', email: 'carol@example.com' }], total: 2 })
    await render(ADMIN)

    await wrapper.find('.member-add-open').trigger('click')
    await flushPromises()
    const options = [...document.querySelectorAll('.workspace-form .pick-option')]
    expect(options.map(option => option.querySelector('span')!.textContent)).toEqual(['Carol Petit'])
    options[0].querySelector('input')!.click()
    const role = document.querySelector<HTMLSelectElement>('.member-role-input')!
    role.value = 'admin'
    role.dispatchEvent(new Event('change'))
    await flushPromises()
    document.querySelector<HTMLButtonElement>('.member-add')!.click()
    await flushPromises()

    expect(api.grantMember).toHaveBeenCalledExactlyOnceWith('kangaroo', 'carol', 'admin')
    expect(api.fetchMembers).toHaveBeenCalledTimes(2)
  })

  it('moves everything to another workspace once its id is typed, and stays', async () => {
    api.moveWorkspace.mockResolvedValue({ environments: ['roo-prod', 'roo-staging'], simulations: ['what-if'] })
    await render(ADMIN)
    api.fetchWorkspace.mockResolvedValue({ id: 'kangaroo', name: 'Team Kangaroo', environmentCount: 0, simulationCount: 0 })

    await wrapper.find('.workspace-move').trigger('click')
    await flushPromises()
    expect(document.querySelector('.move-dialog-text')!.textContent).toContain('Its 2 environments and 1 simulation move to the workspace picked')
    await pickTarget('Platform', 'kangaroo')
    document.querySelector<HTMLButtonElement>('.move-dialog-submit')!.click()
    await flushPromises()

    expect(api.moveWorkspace).toHaveBeenCalledExactlyOnceWith('kangaroo', 'platform')
    expect(router.currentRoute.value.fullPath).toBe('/w/kangaroo/settings')
    expect(wrapper.findAll('.workspace-kpi .kpi-value').map(value => value.text())).toEqual(['0', '0'])
    expect(wrapper.find('.workspace-move').exists()).toBe(false)
  })

  it('merges into another workspace, naming the members who join it, then goes there', async () => {
    api.mergeWorkspace.mockResolvedValue({ environments: [], simulations: [] })
    await render(ADMIN)

    await wrapper.find('.workspace-merge').trigger('click')
    await flushPromises()
    await pickTarget('Platform', 'kangaroo')
    expect([...document.querySelectorAll('.workspace-merged-members li')].map(item => item.textContent)).toEqual(['Alice Martin, admin', 'Bob Durand, user'])
    document.querySelector<HTMLButtonElement>('.move-dialog-submit')!.click()
    await flushPromises()

    expect(api.mergeWorkspace).toHaveBeenCalledExactlyOnceWith('kangaroo', 'platform')
    expect(router.currentRoute.value.fullPath).toBe('/w/platform/settings')
  })

  it('leaves deletion and the list of workspaces to admins', async () => {
    await render([], { environmentCount: 0, simulationCount: 0 })

    expect(wrapper.find('.record-delete').exists()).toBe(false)
    expect(wrapper.find('.back-link').exists()).toBe(false)
  })
})
