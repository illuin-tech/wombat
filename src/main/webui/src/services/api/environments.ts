import type { EnvironmentInfo, LiveEnvironment } from '@/domain/environment'
import { request, requestPage, type Paged, type StatusMessages } from '@/services/api/client'
import type { ListSlice } from '@/services/tools/usePage'

export type { AssetInfo, EnvironmentInfo, LiveEnvironment } from '@/domain/environment'

export const ENVIRONMENT_MESSAGES: StatusMessages = {
  400: 'The environment was refused: check its id, name and description.',
  403: 'You are not allowed to edit environments.',
  404: 'This environment no longer exists.',
  409: 'This environment cannot be changed.',
}

/** The editable properties of an environment: an update replaces all of them. */
export interface EnvironmentFields {
  name: string
  description: string | null
  disabled: boolean
}

export interface EnvironmentCreation extends EnvironmentFields {
  id: string
}

/** The live context includes only environments and assets recognized by the evaluator. */
export function fetchLiveEnvironments(): Promise<LiveEnvironment[]> {
  return request<LiveEnvironment[]>('/api/impact/environments')
}

/** Every environment record of `workspace`, the current one when absent, enabled or not, with its undeleted assets. */
export function fetchEnvironments(workspace?: string | null): Promise<EnvironmentInfo[]> {
  return request<EnvironmentInfo[]>('/api/environments', { workspace })
}

/** The environments whose id, name or description contains `q`, with one of `statuses`, by name. */
export function fetchEnvironmentPage(filters: { q: string; statuses: readonly string[] } & ListSlice): Promise<Paged<EnvironmentInfo>> {
  return requestPage<EnvironmentInfo>('/api/environments', { q: filters.q, status: filters.statuses, offset: filters.offset, limit: filters.limit })
}

function environmentPath(id: string): string {
  return `/api/environments/${encodeURIComponent(id)}`
}

export function fetchEnvironment(id: string): Promise<EnvironmentInfo> {
  return request<EnvironmentInfo>(environmentPath(id), { messages: ENVIRONMENT_MESSAGES })
}

/** A field of an asset that a change set otherwise than the one before it. */
export interface AssetFieldChange {
  /** Its path in the asset, e.g. `settings.namespaces`. */
  path: string
  /** `null` for a field the asset did not have. */
  before: unknown
  /** `null` for a field the change removed. */
  after: unknown
}

/** A change to the definition of an asset, with the asset it left. */
export interface AssetHistoryEntry {
  action: 'CREATE' | 'UPDATE' | 'DELETE'
  changedAt: string
  snapshot: { id: string; name: string | null; type: string; data: unknown }
  /** What differs from the change before: none for the first one, and for a deletion. */
  changes: AssetFieldChange[]
}

function assetHistoryPath(environmentId: string, assetId: string): string {
  return `${environmentPath(environmentId)}/assets/${encodeURIComponent(assetId)}`
}

/** The changes to the definition of an asset, newest first, a page at a time. */
export function fetchAssetHistory(environmentId: string, assetId: string, { offset, limit }: ListSlice): Promise<Paged<AssetHistoryEntry>> {
  return requestPage<AssetHistoryEntry>(`${assetHistoryPath(environmentId, assetId)}/history`, { offset, limit }, { messages: ENVIRONMENT_MESSAGES })
}

/** Where a resolved profile comes from, as its module tells it. */
export interface ProfileOriginInfo {
  name: string
  label: string
  description: string
}

/** A profile resolved for an asset from what it declared, as recorded: a gap, `profile` null, follows an edit of the declared profile. */
export interface ResolvedProfileEntry {
  validFrom: string
  profile: unknown
  origin: ProfileOriginInfo | null
  warnings: string[]
  /** What differs from the profile resolved before it, origin and warnings included: `null` when there is none to compare with, or for a gap. */
  changes: AssetFieldChange[] | null
}

/** The profiles resolved for an asset, newest first, a page at a time. */
export function fetchResolvedProfiles(environmentId: string, assetId: string, { offset, limit }: ListSlice): Promise<Paged<ResolvedProfileEntry>> {
  return requestPage<ResolvedProfileEntry>(`${assetHistoryPath(environmentId, assetId)}/resolved-profiles`, { offset, limit }, { messages: ENVIRONMENT_MESSAGES })
}

export function createEnvironment(body: EnvironmentCreation): Promise<EnvironmentInfo> {
  return request<EnvironmentInfo>('/api/environments', {
    method: 'POST',
    body,
    messages: { ...ENVIRONMENT_MESSAGES, 409: 'An environment with this id already exists.' },
  })
}

export function updateEnvironment(id: string, body: EnvironmentFields): Promise<EnvironmentInfo> {
  return request<EnvironmentInfo>(environmentPath(id), {
    method: 'PUT',
    body,
    messages: { ...ENVIRONMENT_MESSAGES, 409: 'This environment is provisioned: it cannot be edited.' },
  })
}

export function deleteEnvironment(id: string): Promise<void> {
  return request<void>(environmentPath(id), {
    method: 'DELETE',
    messages: { ...ENVIRONMENT_MESSAGES, 409: 'This environment is provisioned or still has assets.' },
  })
}
