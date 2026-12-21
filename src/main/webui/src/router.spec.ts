import { describe, expect, it } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'
import { routes } from '@/router'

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
})
