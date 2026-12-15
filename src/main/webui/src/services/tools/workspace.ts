import { ref } from 'vue'
import type { LocationQueryRaw, RouteLocationNormalized, RouteLocationRaw } from 'vue-router'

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

/** The workspace a route names, `null` for the default one. */
export function workspaceOf(route: Pick<RouteLocationNormalized, 'params'>): string | null {
  const workspace = route.params.workspace
  return typeof workspace === 'string' && workspace !== '' ? workspace : null
}

/** The name of a workspace page's route in a named workspace. */
export function namedWorkspaceRoute(page: WorkspacePage): string {
  return `w-${page}`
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
