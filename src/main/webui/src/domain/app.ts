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
export type SecretWriteMode = 'disabled' | 'database' | 'vault'

export interface AppInfo {
  /** Its Wombat version, `null` when signed out. */
  version: string | null
  /** The `wombat.mode` of the instance, `null` when signed out. */
  mode: NodeMode | null
  /** Its `wombat.secret.write-mode`, i.e. where the secrets page stores them, `null` when signed out. */
  secretWriteMode: SecretWriteMode | null
  auth: { enabled: boolean }
  user: AppUser
  ui: { maxDateRange: { millis: number; label: string } }
}
