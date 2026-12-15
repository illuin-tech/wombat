import { ref, shallowRef } from 'vue'
import type { LocationQueryRaw, RouteLocationNormalized, RouteLocationRaw, RouteRecordNameGeneric } from 'vue-router'
import type { WorkspaceInfo } from '@/domain/workspace'

/** The pages of a workspace: at their own path in the default workspace, under `/w/:workspace` in the others. */
export type WorkspacePage =
  | 'home'
  | 'impact'
  | 'environments'
  | 'environment'
  | 'environment-create'
  | 'simulations'
  | 'simulation'
  | 'simulation-create'

/** The workspace of the last workspace page shown, `null` for the default one: the router sets it after each navigation. */
export const currentWorkspace = ref<string | null>(null)

/** The current workspace's details for the header, once loaded: its settings page refreshes them on each save. */
export const currentWorkspaceInfo = shallowRef<WorkspaceInfo | null>(null)

/** The workspace a route names, `null` for the default one. */
export function workspaceOf(route: Pick<RouteLocationNormalized, 'params'>): string | null {
  const workspace = route.params.workspace
  return typeof workspace === 'string' && workspace !== '' ? workspace : null
}

/** The name of a workspace page's route in a named workspace. */
export function namedWorkspaceRoute(page: WorkspacePage): string {
  return `w-${page}`
}

/**
 * The page to show when switching workspace: the same listing, or the dashboard. An environment or a simulation is in its
 * own workspace only, so its page leads to its listing.
 */
export function sectionOf(name: RouteRecordNameGeneric | null | undefined): WorkspacePage {
  const page = typeof name === 'string' ? name.replace(/^w-/, '') : ''
  if (page.startsWith('environment')) return 'environments'
  if (page.startsWith('simulation')) return 'simulations'
  return 'home'
}

/** A workspace page, in the current workspace unless another is given. */
export function workspaceLocation(
  page: WorkspacePage,
  params: Record<string, string> = {},
  query?: LocationQueryRaw,
  workspace: string | null = currentWorkspace.value,
): RouteLocationRaw {
  const location = workspace !== null
    ? { name: namedWorkspaceRoute(page), params: { ...params, workspace } }
    : Object.keys(params).length > 0 ? { name: page, params } : { name: page }
  return query ? { ...location, query } : location
}

/** An endpoint acting in a workspace, the current one unless another is given: it reads it from `workspace`. */
export function workspaceUrl(url: string, workspace: string | null = currentWorkspace.value): string {
  if (workspace === null) return url
  return `${url}${url.includes('?') ? '&' : '?'}workspace=${encodeURIComponent(workspace)}`
}
