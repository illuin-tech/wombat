import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import WorkspacesPage from './WorkspacesPage.vue'

const api = vi.hoisted(() => ({ fetchWorkspacePage: vi.fn(), createWorkspace: vi.fn() }))

vi.mock('@/services/api/workspaces', () => api)

let wrapper: VueWrapper
let router: Router

async function render(): Promise<void> {
  api.fetchWorkspacePage.mockResolvedValue({ rows: [{ id: 'kangaroo', name: 'Team Kangaroo', icon: '🦘', environmentCount: 2, simulationCount: 1 }], total: 1 })
  const page = { template: '<div />' }
  router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'home', component: page },
      { path: '/w/:workspace', name: 'w-home', component: page },
      { path: '/w/:workspace/settings', name: 'workspace-settings', component: page },
      { path: '/workspaces', name: 'workspaces', component: WorkspacesPage },
    ],
  })
  await router.push('/workspaces')
  wrapper = mount(WorkspacesPage, { global: { plugins: [router] }, attachTo: document.body })
  await flushPromises()
}

afterEach(() => {
  wrapper.unmount()
  document.body.innerHTML = ''
})

describe('WorkspacesPage', () => {
  it('lists the default workspace first, then the workspaces with what they hold', async () => {
    await render()

    const rows = wrapper.findAll('tbody tr')
    expect(rows[0].text()).toContain('This is the default workspace, all users have access to it')
    expect(rows[1].text()).toContain('Team Kangaroo')
    expect(rows[1].findAll('td').slice(1, 3).map(cell => cell.text())).toEqual(['2', '1'])
  })

  it('opens a workspace\'s settings, and the default workspace\'s dashboard', async () => {
    await render()

    await wrapper.findAll('tbody tr')[1].trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.fullPath).toBe('/w/kangaroo/settings')

    await router.push('/workspaces')
    await flushPromises()
    await wrapper.findAll('tbody tr')[0].trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.fullPath).toBe('/')
  })

  it('creates a workspace, its id following its name, then lists it again', async () => {
    await render()
    api.createWorkspace.mockResolvedValue({ id: 'team-wombat', name: 'Team Wombat', environmentCount: 0, simulationCount: 0 })

    await wrapper.find('#newWorkspace').trigger('click')
    await flushPromises()
    const form = document.body.querySelector('.workspace-form') as HTMLFormElement
    const name = form.querySelector('input') as HTMLInputElement
    name.value = 'Team Wombat'
    name.dispatchEvent(new Event('input'))
    await flushPromises()
    form.dispatchEvent(new Event('submit'))
    await flushPromises()

    expect(api.createWorkspace).toHaveBeenCalledWith({ id: 'team-wombat', name: 'Team Wombat', description: null, icon: null })
    expect(api.fetchWorkspacePage).toHaveBeenCalledTimes(2)
  })
})
