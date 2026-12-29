import { describe, expect, it } from 'vitest'
import type { RouteLocationNormalized } from 'vue-router'
import { permissionGuard } from '@/services/auth/guard'
import { canAnywhere, canHere, canIn, settingsLinks } from '@/services/auth/permissions'
import { currentWorkspace } from '@/services/tools/workspace'

function route(meta: RouteLocationNormalized['meta'], fullPath = '/users'): RouteLocationNormalized {
  return { meta, fullPath } as RouteLocationNormalized
}

async function guard(permissions: string[] | null, to: RouteLocationNormalized) {
  const check = permissionGuard(async () => (permissions === null ? null : { permissions }))
  return (check as (to: RouteLocationNormalized) => Promise<unknown>)(to)
}

describe('permission guard', () => {
  it('lets public routes and routes without permission through', async () => {
    expect(await guard(null, route({ public: true }))).toBe(true)
    expect(await guard(null, route({}))).toBe(true)
  })

  it('allows a route whose permission the user holds', async () => {
    expect(await guard(['ui.users.read'], route({ permission: 'ui.users.read' }))).toBe(true)
  })

  it('sends to the forbidden view when the permission is missing', async () => {
    expect(await guard(['ui.dashboard.read'], route({ permission: 'ui.users.read' }))).toEqual({
      name: 'forbidden', query: { from: '/users' }, replace: true,
    })
  })
})

describe('settings menu links', () => {
  it('shows each link only with its permission', () => {
    expect(settingsLinks({ permissions: ['ui.dashboard.read'] })).toEqual([])
    expect(settingsLinks({ permissions: ['ui.apikeys.manage'] }).map(link => link.label)).toEqual(['API keys'])
    expect(settingsLinks({ permissions: ['ui.users.read', 'ui.apikeys.manage'] }).map(link => link.to)).toEqual(['/api-keys', '/users'])
    expect(settingsLinks({ permissions: ['ui.users.read', 'ui.apikeys.manage', 'ui.modules.read'] }).map(link => link.label)).toEqual(['Modules', 'API keys', 'Users'])
    expect(settingsLinks(null)).toEqual([])
  })

  it('shows the workers link on an aggregator only, to those who may read them', () => {
    const user = { permissions: ['ui.modules.read', 'ui.workers.read'] }
    expect(settingsLinks(user, { mode: 'aggregator' }).map(link => link.label)).toEqual(['Modules', 'Workers'])
    expect(settingsLinks(user, { mode: 'standalone' }).map(link => link.label)).toEqual(['Modules'])
    expect(settingsLinks(user).map(link => link.label)).toEqual(['Modules'])
    expect(settingsLinks({ permissions: ['ui.modules.read'] }, { mode: 'aggregator' }).map(link => link.label)).toEqual(['Modules'])
  })

  it('shows the secrets link with a writable store only, to those who manage them', () => {
    const user = { permissions: ['ui.modules.read', 'ui.secrets.manage'] }
    expect(settingsLinks(user, { secretWriteMode: 'database' }).map(link => link.label)).toEqual(['Modules', 'Secrets'])
    expect(settingsLinks(user, { secretWriteMode: 'vault' }).map(link => link.label)).toEqual(['Modules', 'Secrets'])
    expect(settingsLinks(user, { secretWriteMode: 'disabled' }).map(link => link.label)).toEqual(['Modules'])
    expect(settingsLinks(user, { secretWriteMode: null }).map(link => link.label)).toEqual(['Modules'])
    expect(settingsLinks({ permissions: ['ui.modules.read'] }, { secretWriteMode: 'database' }).map(link => link.label)).toEqual(['Modules'])
  })
})

describe('permissions in workspaces', () => {
  const member = {
    permissions: ['ui.apikeys.manage'],
    workspaces: [{ id: 'team-a', permissions: ['ui.environments.read'] }],
  }
  const admin = { permissions: ['ui.environments.read'], everyWorkspace: ['ui.environments.read'] }

  it('hold in the default workspace from the user\'s own, and in a named one from their grants there', () => {
    expect(canIn(member, 'ui.environments.read', 'team-a')).toBe(true)
    expect(canIn(member, 'ui.environments.read', 'team-b')).toBe(false)
    expect(canIn(member, 'ui.environments.read', null)).toBe(false)
    expect(canIn(admin, 'ui.environments.read', 'team-b')).toBe(true)
    expect(canAnywhere(member, 'ui.environments.read')).toBe(true)
    expect(canAnywhere(member, 'ui.simulations.read')).toBe(false)
  })

  it('hold in the current workspace for the pages', () => {
    currentWorkspace.value = 'team-a'
    expect(canHere(member, 'ui.environments.read')).toBe(true)
    currentWorkspace.value = null
    expect(canHere(member, 'ui.environments.read')).toBe(false)
  })

  it('are checked in the workspace of a page, and home opens to a member of any workspace', async () => {
    const check = permissionGuard(async () => member) as (to: RouteLocationNormalized) => Promise<unknown>
    const page = (workspace: string) => ({ name: 'w-environments', meta: { permission: 'ui.environments.read', workspacePage: true }, params: { workspace }, fullPath: `/w/${workspace}/environments` })

    expect(await check(page('team-a') as unknown as RouteLocationNormalized)).toBe(true)
    expect(await check(page('team-b') as unknown as RouteLocationNormalized)).toEqual({ name: 'forbidden', query: { from: '/w/team-b/environments' }, replace: true })
    const home = { name: 'home', meta: { permission: 'ui.environments.read', workspacePage: true }, params: {}, fullPath: '/' }
    expect(await check(home as unknown as RouteLocationNormalized)).toBe(true)
  })
})
