import type { WorkspaceCreation, WorkspaceFields, WorkspaceInfo } from '@/domain/workspace'
import { request, requestPage, type Paged, type StatusMessages } from '@/services/api/client'
import type { ListSlice } from '@/services/tools/usePage'

export type { WorkspaceCreation, WorkspaceFields, WorkspaceInfo } from '@/domain/workspace'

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
