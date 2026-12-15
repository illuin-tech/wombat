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

export interface AppInfo {
  auth: { enabled: boolean }
  user: AppUser
  ui: { maxDateRange: { millis: number; label: string } }
}
