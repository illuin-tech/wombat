import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import { currentWorkspace, currentWorkspaceInfo } from '@/services/tools/workspace'
import WorkspacePage from './WorkspacePage.vue'

const session = vi.hoisted(() => ({ setPermissions: (_permissions: string[]): void => {} }))
const api = vi.hoisted(() => ({ fetchWorkspace: vi.fn(), updateWorkspace: vi.fn(), deleteWorkspace: vi.fn() }))

vi.mock('@/services/auth/session', async () => {
  const { readonly, ref } = await import('vue')
  const appInfo = ref<unknown>(null)
  session.setPermissions = permissions => {
    appInfo.value = { auth: { enabled: true }, user: { authenticated: true, name: 'someone', roles: [], permissions }, ui: { maxDateRange: { millis: 0, label: '' } } }
  }
  return { useAppInfo: () => ({ appInfo: readonly(appInfo) }), loadAppInfo: vi.fn() }
})
vi.mock('@/services/api/workspaces', () => api)

let wrapper: VueWrapper
let router: Router

async function render(permissions: string[], counts = { environmentCount: 2, simulationCount: 1 }): Promise<void> {
  session.setPermissions(permissions)
  api.fetchWorkspace.mockResolvedValue({ id: 'kangaroo', name: 'Team Kangaroo', icon: '🦘', description: 'The **kangaroo** team', ...counts })
  const page = { template: '<div />' }
  router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/workspaces', name: 'workspaces', component: page },
      { path: '/w/:workspace/settings', name: 'workspace-settings', component: WorkspacePage },
      { path: '/w/:workspace/environments', name: 'w-environments', component: page },
      { path: '/w/:workspace/simulations', name: 'w-simulations', component: page },
    ],
  })
  await router.push('/w/kangaroo/settings')
  wrapper = mount(WorkspacePage, { global: { plugins: [router] }, attachTo: document.body })
  await flushPromises()
}

afterEach(() => {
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

  it('leaves deletion and the list of workspaces to admins', async () => {
    await render([], { environmentCount: 0, simulationCount: 0 })

    expect(wrapper.find('.record-delete').exists()).toBe(false)
    expect(wrapper.find('.back-link').exists()).toBe(false)
  })
})
