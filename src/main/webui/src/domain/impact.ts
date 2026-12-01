export type ServiceFamily = 'UNKNOWN' | 'KUBERNETES_CONTAINER' | 'LLM'
export type ActivityRegime = 'UNKNOWN' | 'MEASURED' | 'MODELED'

export interface AssetType {
  namespace: string
  localName: string
  name: string
  regime: ActivityRegime
  family: ServiceFamily
}

export interface FootprintImpactItem {
  value: number
  warnings?: string[]
}

export interface FootprintImpact {
  unit: string
  description: string
  embedded: FootprintImpactItem
  use: FootprintImpactItem
}

export interface Footprint {
  gwp: FootprintImpact | null
  pe: FootprintImpact | null
  adp: FootprintImpact | null
  energy: FootprintImpact | null
}

export interface AssetIdentity {
  id: string
  environmentId: string
  /** The asset's type name. */
  type: string
}

export interface ClusterInfo {
  id: string
  namespace: string
}

export interface ServerSpecification {
  vcpu: number | null
  memory: number | null
  ssdStorage: number | null
  hddStorage: number | null
  gpuUnits: number | null
  platform: string | null
}

/** Server profiles are module records and may contain module-specific properties. */
export interface ServerProfile {
  provider?: string
  instanceType?: string
  location?: string
  lifespan?: string
  [key: string]: unknown
}

export interface BaseServiceImpact {
  serviceId: string
  assetType: AssetType
  footprint: Footprint
  profile: unknown
}

export interface KubernetesImpact extends BaseServiceImpact {
  profile: ServerProfile | null
  share: number
  location: ClusterInfo | null
  serverSpecification: ServerSpecification | null
  loadPercent: number
  nodeCount: number
}

export type TokenKind = 'INPUT' | 'CACHED_INPUT' | 'OUTPUT'

/** Token counts by kind, `CACHED_INPUT` being part of `INPUT`. A kind left out was not measured, which differs from 0. */
export type TokenUsage = Partial<Record<TokenKind, number>>

export interface LLMImpact extends BaseServiceImpact {
  provider: string | null
  model: string | null
  location: string | null
  tokens: TokenUsage
  requestCount: number
}

export type ServiceImpact = KubernetesImpact | LLMImpact

export interface TimeRangeJson {
  start: string
  end: string
  resolution?: string
}

/**
 * Where the profile an asset was evaluated with comes from: `DECLARED`, or an origin the module inferring it defines,
 * served with its label and description.
 */
export interface ProfileOrigin {
  name: string
  label: string
  description: string
}

export interface AssetImpact {
  assetIdentity: AssetIdentity
  footprint: Footprint
  serviceImpacts: ServiceImpact[]
  provider: 'BOAVIZTA' | 'ECOLOGITS'
  range: TimeRangeJson | null
  profileOrigin: ProfileOrigin
  /** What the evaluation had to assume, e.g. to infer the asset's profile; empty when nothing. */
  warnings: string[]
  /** The activity the impact was evaluated from, as the core resolved it; absent from simulations' results. */
  activity?: ActivityData | null
}

/** An asset's CPU usage over the range: absolute, or a ratio of the capacity of each of its nodes. */
export type CPUUsage = { type: 'nanocores'; nanocores: number } | { type: 'relative'; ratio: number }

export interface KubernetesActivityData {
  regime: ActivityRegime
  serviceIds: string[]
  range: TimeRangeJson
  cpuUsage: CPUUsage
  containerShares: Record<string, number>
  containerLocations: Record<string, ClusterInfo>
}

export interface LLMActivityData {
  regime: ActivityRegime
  serviceIds: string[]
  range: TimeRangeJson
  services: Record<string, { provider: string; model: string; location: string; tokens: TokenUsage; requestCount: number }>
}

export type ActivityData = KubernetesActivityData | LLMActivityData

export function isKubernetesActivity(activity: ActivityData): activity is KubernetesActivityData {
  return 'cpuUsage' in activity
}

/** `status.metadata.failures` of the impact responses: an asset left out of them because its evaluation failed. */
export interface AssetEvaluationFailure {
  assetIdentity: AssetIdentity
  reason: string
}

/** The impacts of the assets evaluated, and the assets that could not be. */
export interface ImpactResult {
  impacts: AssetImpact[]
  failures: AssetEvaluationFailure[]
}

export interface ImpactRequest {
  sourceTimeRange?: { start: string; end: string }
  environments: { id: string; assets?: { id: string; serviceIds?: string[] }[] }[]
}

export interface TimelineBucket {
  embedded: number
  use: number
}

export interface TimelineSeries {
  key: 'gwp' | 'pe' | 'adp'
  label: string
  unit: string
  buckets: TimelineBucket[]
}

export interface TimelineResponse {
  stepMs: number
  stepLabel: string
  stepPlural: string
  bucketStarts: number[]
  series: TimelineSeries[]
}

/** `status.metadata.failures` of the impact responses, both successful and no-data ones; malformed entries are left out. */
export function evaluationFailures(metadata: Record<string, unknown>): AssetEvaluationFailure[] {
  const failures = metadata.failures
  if (!Array.isArray(failures)) return []
  return failures.filter((failure): failure is AssetEvaluationFailure => {
    if (!failure || typeof failure !== 'object') return false
    const { assetIdentity, reason } = failure as Record<string, unknown>
    return typeof reason === 'string'
      && !!assetIdentity && typeof assetIdentity === 'object'
      && typeof (assetIdentity as Record<string, unknown>).id === 'string'
  })
}

export function isKubernetesImpact(impact: ServiceImpact): impact is KubernetesImpact {
  return 'loadPercent' in impact
}

export function isLLMImpact(impact: ServiceImpact): impact is LLMImpact {
  return 'requestCount' in impact
}
