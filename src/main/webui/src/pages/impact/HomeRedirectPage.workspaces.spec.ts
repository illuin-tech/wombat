import { describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import App from '@/App.vue'
import { router } from '@/router'

/* Apart from HomeRedirectPage.spec.ts: the app info is loaded once per module */
const api = vi.hoisted(() => ({
  fetchAppInfo: vi.fn(),
  fetchLiveEnvironments: vi.fn(),
}))

vi.mock('@/services/api/app', () => ({ fetchAppInfo: api.fetchAppInfo }))
vi.mock('@/services/api/environments', async importOriginal => ({
  ...await importOriginal<typeof import('@/services/api/environments')>(),
  fetchLiveEnvironments: api.fetchLiveEnvironments,
}))

describe('HomeRedirectPage, for a member of workspaces only', () => {
  it('sends them to their first workspace, which they read, rather than the default one', async () => {
    api.fetchAppInfo.mockResolvedValue({
      auth: { enabled: true },
      user: {
        authenticated: true, name: 'member', roles: [], permissions: ['ui.apikeys.manage'],
        workspaces: [{ id: 'team-a', permissions: ['ui.dashboard.read', 'ui.environments.read'] }],
      },
      ui: { maxDateRange: { millis: 90 * 86_400_000, label: '90 days' } },
    })
    api.fetchLiveEnvironments.mockResolvedValue([])

    await router.push('/')
    await router.isReady()
    mount(App, { global: { plugins: [router] } })
    await flushPromises()

    expect(router.currentRoute.value.fullPath).toBe('/w/team-a')
  })
})
