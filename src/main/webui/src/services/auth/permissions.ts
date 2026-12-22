import type { Permission } from '@/domain/access'
import type { NodeMode } from '@/domain/app'
import { currentWorkspace } from '@/services/tools/workspace'
export type { Permission } from '@/domain/access'

export interface PermissionHolder {
  /** Held in the instance and its default workspace. */
  permissions: readonly string[]
  /** Held in every named workspace. */
  everyWorkspace?: readonly string[]
  /** Held in each named workspace the user is a member of. */
  workspaces?: readonly { id: string; permissions: readonly string[] }[]
}

export function can(user: PermissionHolder | null | undefined, permission: Permission): boolean {
  return !!user && user.permissions.includes(permission)
}

/** In a workspace, `null` for the default one. */
export function canIn(user: PermissionHolder | null | undefined, permission: Permission, workspace: string | null): boolean {
  if (workspace === null) return can(user, permission)
  return !!user && ((user.everyWorkspace ?? []).includes(permission)
    || (user.workspaces ?? []).some(member => member.id === workspace && member.permissions.includes(permission)))
}

/** Anywhere: in the default workspace, or in a named one. */
export function canAnywhere(user: PermissionHolder | null | undefined, permission: Permission): boolean {
  return can(user, permission)
    || !!user && ((user.everyWorkspace ?? []).includes(permission) || (user.workspaces ?? []).some(member => member.permissions.includes(permission)))
}

/** In the workspace of the current page. */
export function canHere(user: PermissionHolder | null | undefined, permission: Permission): boolean {
  return canIn(user, permission, currentWorkspace.value)
}

export interface MenuLink {
  label: 'Users' | 'API keys' | 'Modules' | 'Workers' | 'Workspaces'
  to: string
  permission: Permission
  icon: 'key' | 'users' | 'modules' | 'workers' | 'workspaces'
  /** Only shown by an instance in this mode. */
  mode?: NodeMode
}

const SETTINGS_LINKS: MenuLink[] = [
  { label: 'Modules', to: '/modules', permission: 'ui.modules.read', icon: 'modules' },
  { label: 'Workers', to: '/workers', permission: 'ui.workers.read', icon: 'workers', mode: 'aggregator' },
  { label: 'API keys', to: '/api-keys', permission: 'ui.apikeys.manage', icon: 'key' },
  { label: 'Users', to: '/users', permission: 'ui.users.read', icon: 'users' },
  { label: 'Workspaces', to: '/workspaces', permission: 'ui.workspaces.manage', icon: 'workspaces' },
]

/** The links of the header Settings menu the user may follow, on an instance in this mode. */
export function settingsLinks(user: PermissionHolder | null | undefined, mode?: NodeMode | null): MenuLink[] {
  return SETTINGS_LINKS.filter(link => can(user, link.permission) && (!link.mode || link.mode === mode))
}
