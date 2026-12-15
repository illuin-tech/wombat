import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import App from '@/App.vue'
import { router } from '@/router'

const api = vi.hoisted(() => ({ fetchAppInfo: vi.fn() }))

vi.mock('@/services/api/app', () => ({ fetchAppInfo: api.fetchAppInfo }))

/* The network itself, to see which workspace each call names */
function respond(url: string): Response {
  const payload = url.startsWith('/api/workspaces/') ? { id: 'kangaroo', name: 'Team Kangaroo', environmentCount: 0, simulationCount: 0 } : []
  return new Response(JSON.stringify({ status: { message: 'Success', metadata: { total: 0 } }, payload }), { status: 200 })
}

describe('App', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('loads a page again in the workspace it shows, rather than keeping the previous one\'s data', async () => {
    api.fetchAppInfo.mockResolvedValue({
      auth: { enabled: false },
      user: { authenticated: false, name: null, roles: [], permissions: ['ui.environments.read'], everyWorkspace: ['ui.environments.read'] },
      ui: { maxDateRange: { millis: 90 * 86_400_000, label: '90 days' } },
    })
    vi.stubGlobal('fetch', vi.fn().mockImplementation(async (url: string) => respond(url)))

    await router.push('/environments')
    await router.isReady()
    mount(App, { global: { plugins: [router] } })
    await flushPromises()
    await router.push('/w/kangaroo/environments')
    await flushPromises()

    const listings = vi.mocked(fetch).mock.calls.map(call => String(call[0])).filter(url => url.startsWith('/api/environments?'))
    expect(listings).toHaveLength(2)
    expect(listings[0]).not.toContain('workspace=')
    expect(listings[1]).toContain('workspace=kangaroo')
  })
})
