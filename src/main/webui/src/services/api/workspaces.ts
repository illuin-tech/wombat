import type { Moved, WorkspaceCreation, WorkspaceFields, WorkspaceInfo, WorkspaceMember, WorkspaceRole } from '@/domain/workspace'
import { ApiError, request, requestPage, type Paged, type StatusMessages } from '@/services/api/client'
import type { ListSlice } from '@/services/tools/usePage'

export type { Moved, WorkspaceCreation, WorkspaceFields, WorkspaceInfo, WorkspaceMember, WorkspaceRole } from '@/domain/workspace'

export const WORKSPACE_MESSAGES: StatusMessages = {
  400: 'Not saved: fix the highlighted fields.',
  403: 'You cannot manage this workspace.',
  404: 'This workspace no longer exists.',
}

function workspacePath(id: string): string {
  return `/api/workspaces/${encodeURIComponent(id)}`
}

/** The workspaces the user is a member of, every one for admins, whose id, name or description contains `q`, by name. */
export function fetchWorkspacePage(filters: { q: string } & ListSlice): Promise<Paged<WorkspaceInfo>> {
  return requestPage<WorkspaceInfo>('/api/workspaces', { ...filters }, { messages: WORKSPACE_MESSAGES })
}

export function fetchWorkspace(id: string): Promise<WorkspaceInfo> {
  return request<WorkspaceInfo>(workspacePath(id), { messages: WORKSPACE_MESSAGES })
}

export function createWorkspace(body: WorkspaceCreation): Promise<WorkspaceInfo> {
  return request<WorkspaceInfo>('/api/workspaces', {
    method: 'POST',
    body,
    messages: { ...WORKSPACE_MESSAGES, 409: 'A workspace with this id already exists.' },
  })
}

export function updateWorkspace(id: string, body: WorkspaceFields): Promise<WorkspaceInfo> {
  return request<WorkspaceInfo>(workspacePath(id), { method: 'PUT', body, messages: WORKSPACE_MESSAGES })
}

export function deleteWorkspace(id: string): Promise<void> {
  return request<void>(workspacePath(id), {
    method: 'DELETE',
    messages: { ...WORKSPACE_MESSAGES, 409: 'This workspace still holds environments or simulations: move them first.' },
  })
}

const MOVE_MESSAGES: StatusMessages = {
  ...WORKSPACE_MESSAGES,
  403: 'Moving there needs writing environments and simulations in both workspaces.',
  404: 'This workspace or the target no longer exists.',
}

/**
 * Moves environments, with their assets, and simulations from the current workspace to `to`, `null` for the default
 * one, all or none. A move splitting a simulation from an environment it copies from is refused: see {@link jointMove}.
 */
export function moveItems(items: Moved, to: string | null): Promise<Moved> {
  return request<Moved>('/api/workspaces/move', {
    method: 'POST',
    body: { to, ...items },
    messages: { ...MOVE_MESSAGES, 404: 'What you are moving, or the target workspace, no longer exists.' },
  })
}

/** What a refused move offers to move together instead, when that goes through as is. */
export function jointMove(error: unknown): Moved | null {
  return error instanceof ApiError && error.status === 409 ? (error.metadata.joint as Moved | undefined) ?? null : null
}

/** Moves every environment and simulation of the workspace to `to`, `null` for the default one; the workspace stays. */
export function moveWorkspace(id: string, to: string | null): Promise<Moved> {
  return request<Moved>(`${workspacePath(id)}/move`, { method: 'POST', body: { to }, messages: MOVE_MESSAGES })
}

/** Moves everything to `to`, makes the members members there, then deletes the workspace. */
export function mergeWorkspace(id: string, to: string | null): Promise<Moved> {
  return request<Moved>(`${workspacePath(id)}/merge`, { method: 'POST', body: { to }, messages: MOVE_MESSAGES })
}

export function fetchMembers(id: string): Promise<WorkspaceMember[]> {
  return request<WorkspaceMember[]>(`${workspacePath(id)}/members`, { messages: WORKSPACE_MESSAGES })
}

/** Grants `role` in the workspace, replacing the one the user had there. */
export function grantMember(id: string, userId: string, role: WorkspaceRole): Promise<void> {
  return request<void>(`${workspacePath(id)}/members/${encodeURIComponent(userId)}`, {
    method: 'PUT',
    body: { role },
    messages: { ...WORKSPACE_MESSAGES, 404: 'This workspace or this user no longer exists.' },
  })
}

export function removeMember(id: string, userId: string): Promise<void> {
  return request<void>(`${workspacePath(id)}/members/${encodeURIComponent(userId)}`, { method: 'DELETE', messages: WORKSPACE_MESSAGES })
}
