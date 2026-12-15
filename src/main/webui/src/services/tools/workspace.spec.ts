import { afterEach, describe, expect, it } from 'vitest'
import type { RouteLocationNormalized } from 'vue-router'
import { currentWorkspace, workspaceLocation, workspaceOf, workspaceUrl } from '@/services/tools/workspace'

describe('workspace', () => {
  afterEach(() => {
    currentWorkspace.value = null
  })

  it('locates a page in the default workspace by its own route, and in a named one under /w/:workspace', () => {
    expect(workspaceLocation('environments')).toEqual({ name: 'environments' })
    expect(workspaceLocation('environment', { id: 'prod' }, { tab: 'assets' })).toEqual({ name: 'environment', params: { id: 'prod' }, query: { tab: 'assets' } })

    currentWorkspace.value = 'team-a'
    expect(workspaceLocation('environment', { id: 'prod' })).toEqual({ name: 'w-environment', params: { id: 'prod', workspace: 'team-a' } })
    expect(workspaceLocation('environments', {}, undefined, null)).toEqual({ name: 'environments' })
    expect(workspaceLocation('home', {}, undefined, 'team-b')).toEqual({ name: 'w-home', params: { workspace: 'team-b' } })
  })

  it('names the workspace of an endpoint, the current one unless told otherwise', () => {
    expect(workspaceUrl('/api/environments')).toBe('/api/environments')
    currentWorkspace.value = 'team a'
    expect(workspaceUrl('/api/environments')).toBe('/api/environments?workspace=team%20a')
    expect(workspaceUrl('/api/assets?environmentId=prod')).toBe('/api/assets?environmentId=prod&workspace=team%20a')
    expect(workspaceUrl('/api/environments', null)).toBe('/api/environments')
  })

  it('reads the workspace a route names', () => {
    expect(workspaceOf({ params: { workspace: 'team-a' } } as unknown as RouteLocationNormalized)).toBe('team-a')
    expect(workspaceOf({ params: {} } as unknown as RouteLocationNormalized)).toBeNull()
  })
})
