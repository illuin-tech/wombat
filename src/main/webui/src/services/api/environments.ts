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

/** A period of an asset's history; `validTo` is null while it is open. */
interface HistoryPeriod {
  id: number
  validFrom: string
  validTo: string | null
}

/** A profile inferred from a declared one (e.g. from a cluster's nodes), as its module recorded it. */
export interface InferredProfilePeriod extends HistoryPeriod {
  /** The format its module recorded it in, e.g. `wombat.server.v1`. */
  format: string
  profile: unknown
}

/** A profile an asset declared, with the profiles inferred from it. */
export interface ProfilePeriod extends HistoryPeriod {
  assetType: string
  profile: unknown
  inferred: InferredProfilePeriod[]
}

/** A configuration an asset had: the fields of its definition its resolvers read when resolving. */
export interface ConfigurationPeriod extends HistoryPeriod {
  assetType: string
  configuration: Record<string, unknown>
}

/** The history of an asset, oldest first: impacts and costs are evaluated with the profile and configuration of the time. */
export interface AssetHistory {
  profiles: ProfilePeriod[]
  configurations: ConfigurationPeriod[]
}

function assetHistoryPath(environmentId: string, assetId: string): string {
  return `${environmentPath(environmentId)}/assets/${encodeURIComponent(assetId)}`
}

/** The profiles and the configurations an asset had over time. */
export function fetchAssetHistory(environmentId: string, assetId: string): Promise<AssetHistory> {
  return request<AssetHistory>(`${assetHistoryPath(environmentId, assetId)}/history`, { messages: ENVIRONMENT_MESSAGES })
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
