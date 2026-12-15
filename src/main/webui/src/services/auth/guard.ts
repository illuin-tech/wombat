import type { NavigationGuard, RouteLocationNormalized } from 'vue-router'
import { can, canAnywhere, canIn, type PermissionHolder } from '@/services/auth/permissions'
import { workspaceOf } from '@/services/tools/workspace'

/**
 * Client-side mirror of the server's page permissions: the server already refuses the page, this only
 * avoids navigating within the SPA to a view whose data the user cannot load.
 */
export function permissionGuard(currentUser: () => Promise<PermissionHolder | null>): NavigationGuard {
  return async (to: RouteLocationNormalized) => {
    const permission = to.meta.permission
    if (to.meta.public || !permission)
      return true

    const user = await currentUser().catch(() => null)
    /* Home leads to a dashboard the user reads, maybe only in a workspace */
    const allowed = to.name === 'home'
      ? canAnywhere(user, permission)
      : to.meta.workspacePage ? canIn(user, permission, workspaceOf(to)) : can(user, permission)
    if (allowed)
      return true
    return { name: 'forbidden', query: { from: to.fullPath }, replace: true }
  }
}
