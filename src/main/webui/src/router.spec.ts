import { describe, expect, it, vi } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'
import { routes } from '@/router'
import type { SecretWriteMode } from '@/domain/app'

const session = vi.hoisted(() => ({ loadAppInfo: vi.fn() }))

vi.mock('@/services/auth/session', async () => {
  const { ref } = await import('vue')
  return { useAppInfo: () => ({ appInfo: ref(null) }), loadAppInfo: session.loadAppInfo }
})

describe('routes', () => {
  const router = createRouter({ history: createMemoryHistory(), routes })

  it('mount the workspace pages at their path for the default workspace, and under /w/:workspace for the others', () => {
    expect(router.resolve('/environments/prod')).toMatchObject({ name: 'environment', params: { id: 'prod' } })
    expect(router.resolve('/w/team-a/environments/prod')).toMatchObject({
      name: 'w-environment', params: { id: 'prod', workspace: 'team-a' }, meta: { workspacePage: true },
    })
    expect(router.resolve('/w/team-a')).toMatchObject({ name: 'w-home', params: { workspace: 'team-a' } })
    expect(router.resolve('/w/team-a/impact/prod')).toMatchObject({ name: 'w-impact', params: { environment: 'prod', workspace: 'team-a' } })
    expect(router.resolve('/modules')).toMatchObject({ name: 'modules' })
    expect(router.resolve('/workers')).toMatchObject({ name: 'workers' })
  })

  it.each<[SecretWriteMode, string]>([['database', 'secrets'], ['vault', 'secrets'], ['disabled', 'home']])(
    'lead to the secrets page only with a writable store: %s', async (secretWriteMode, name) => {
      session.loadAppInfo.mockResolvedValue({ secretWriteMode })
      const own = createRouter({ history: createMemoryHistory(), routes })

      await own.push('/secrets')

      expect(own.currentRoute.value.name).toBe(name)
    })
})
