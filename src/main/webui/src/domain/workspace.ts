/** What a workspace is called: its name, description and icon, an emoji or two capital letters or digits. */
export interface WorkspaceFields {
  name: string
  description?: string | null
  icon?: string | null
}

export interface WorkspaceCreation extends WorkspaceFields {
  id: string
}

export interface WorkspaceInfo extends WorkspaceFields {
  id: string
  environmentCount: number
  simulationCount: number
  createdAt?: string | null
  updatedAt?: string | null
}

/** What a move or a merge moved, by id. */
export interface Moved {
  environments: string[]
  simulations: string[]
}

export type WorkspaceRole = 'user' | 'admin'

/** Someone granted a role in a workspace. */
export interface WorkspaceMember {
  userId: string
  name: string
  email: string | null
  role: WorkspaceRole
  grantedAt: string | null
}

/** The badge of a workspace: its emoji, else the initial of its name. */
export function workspaceBadge(workspace: Pick<WorkspaceFields, 'name' | 'icon'>): string {
  return workspace.icon?.trim() || (workspace.name.trim()[0] ?? '?').toUpperCase()
}
