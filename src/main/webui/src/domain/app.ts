export interface AppUser {
  authenticated: boolean
  name: string | null
  picture?: string | null
  roles: string[]
  /** Held in the instance and its default workspace. */
  permissions: string[]
  /** Held in every named workspace. */
  everyWorkspace?: string[]
  /** Held in each named workspace the user is a member of. */
  workspaces?: { id: string; permissions: string[] }[]
}

export type NodeMode = 'standalone' | 'aggregator' | 'worker'

export interface AppInfo {
  /** Its Wombat version. */
  version: string
  /** The `wombat.mode` of the instance. */
  mode: NodeMode
  auth: { enabled: boolean }
  user: AppUser
  ui: { maxDateRange: { millis: number; label: string } }
}
