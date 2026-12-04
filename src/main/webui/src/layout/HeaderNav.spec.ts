import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import HeaderNav from './HeaderNav.vue'

const session = vi.hoisted(() => ({ setPermissions: (_permissions: string[]): void => {} }))

vi.mock('@/services/auth/session', async () => {
  const { readonly, ref } = await import('vue')
  const appInfo = ref<unknown>(null)
  session.setPermissions = permissions => {
    appInfo.value = { auth: { enabled: true }, user: { authenticated: true, name: 'someone', roles: [], permissions }, ui: { maxDateRange: { millis: 0, label: '' } } }
  }
  return { useAppInfo: () => ({ appInfo: readonly(appInfo) }), loadAppInfo: vi.fn() }
})

let wrapper: VueWrapper

async function render(permissions: string[], path = '/'): Promise<void> {
  session.setPermissions(permissions)
  const page = { template: '<div />' }
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'home', component: page },
      { path: '/environments', name: 'environments', component: page },
      { path: '/simulations', name: 'simulations', component: page },
      { path: '/encyclopaedia', name: 'encyclopaedia', component: page },
      { path: '/encyclopaedia/:format', name: 'encyclopaedia-type', component: page },
      { path: '/api-keys', name: 'api-keys', component: page },
    ],
  })
  await router.push(path)
  wrapper = mount(HeaderNav, { global: { plugins: [router] } })
  await flushPromises()
}

afterEach(() => wrapper.unmount())

describe('HeaderNav', () => {
  it('reads Monitor, Simulate, Encyclopaedia, Settings, the Encyclopaedia current on its pages', async () => {
    await render(['ui.apikeys.manage', 'ui.environments.read', 'ui.simulations.read', 'ui.encyclopaedia.read'], '/encyclopaedia/model-id')

    const entries = wrapper.findAll('.header-nav > .header-nav-link, .header-nav > .header-nav-menu > .header-nav-trigger').map(entry => entry.text())
    expect(entries).toEqual(['Monitor', 'Simulate', 'Encyclopaedia', 'Settings'])
    expect(wrapper.find('#encyclopaediaLink').attributes('aria-current')).toBe('page')
  })

  it('lists the Environments under Monitor, which is current on them', async () => {
    await render(['ui.apikeys.manage', 'ui.environments.read'], '/environments')

    expect(wrapper.find('#monitorMenu .header-nav-dropdown #environmentsLink').text()).toBe('Environments')
    expect(wrapper.find('#monitorLink').classes()).toContain('current')
  })

  it('makes Monitor a plain link without the Environments permission', async () => {
    await render(['ui.apikeys.manage'])

    expect(wrapper.find('#monitorMenu').exists()).toBe(false)
    expect(wrapper.find('#environmentsLink').exists()).toBe(false)
    expect(wrapper.find('#monitorLink').attributes('aria-current')).toBe('page')
  })

  it('leaves the Encyclopaedia out without its permission', async () => {
    await render(['ui.apikeys.manage', 'ui.simulations.read'])

    expect(wrapper.find('#encyclopaediaLink').exists()).toBe(false)
  })
})
