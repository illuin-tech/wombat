import {
  type ActivityData,
  type ClusterInfo,
  type KubernetesImpact,
  type ServiceImpact,
  type TimeRangeJson,
  isKubernetesActivity,
  isKubernetesImpact,
  isLLMImpact,
} from '@/domain/impact'

const MS_PER_HOUR = 3_600_000
const NANOCORES_PER_CORE = 1_000_000_000
const HOURS_PER_DAY = 24

/** What an LLM service did over the period. A count is null when its source does not measure it, a mean when it cannot be told. */
export interface LlmServiceActivity {
  kind: 'llm'
  provider: string | null
  model: string | null
  location: string | null
  inputTokenCount: number | null
  cachedInputTokenCount: number | null
  outputTokenCount: number | null
  outputTokensPerDay: number | null
  requestCount: number
  requestsPerDay: number | null
  outputTokensPerRequest: number | null
}

/** What a Kubernetes service did over the period: its part of its asset's CPU time. */
export interface KubernetesServiceActivity {
  kind: 'kubernetes'
  location: ClusterInfo | null
  cpuShare: number
  /** Null when its asset's cores cannot be told, see `assetCpuUsageCores`. */
  cpuUsageCores: number | null
}

export type ServiceActivity = LlmServiceActivity | KubernetesServiceActivity

/** The length of the period in hours, 0 when it is unknown. NaN for a malformed bound, which fails a `> 0` test alike. */
export function rangeHours(range: TimeRangeJson | null): number {
  return range ? (Date.parse(range.end) - Date.parse(range.start)) / MS_PER_HOUR : 0
}

/**
 * The asset's mean CPU in cores, from the activity its impact was evaluated from: as measured, or its ratio of the
 * capacity of each of its nodes. Null without an activity, or for a ratio of an unknown vCPU.
 */
export function assetCpuUsageCores(activity: ActivityData | null | undefined, impact: KubernetesImpact): number | null {
  if (!activity || !isKubernetesActivity(activity))
    return null
  if (activity.cpuUsage.type === 'nanocores')
    return activity.cpuUsage.nanocores / NANOCORES_PER_CORE
  const vcpu = impact.serverSpecification?.vcpu ?? 0
  return vcpu > 0 ? activity.cpuUsage.ratio * vcpu * impact.nodeCount : null
}

/** The activity of a service of an asset evaluated over `range` from `activity`, null for a family without one. */
export function serviceActivity(impact: ServiceImpact, range: TimeRangeJson | null, activity?: ActivityData | null): ServiceActivity | null {
  if (isKubernetesImpact(impact)) {
    const assetCores = assetCpuUsageCores(activity, impact)
    return {
      kind: 'kubernetes',
      location: impact.location,
      cpuShare: impact.share,
      cpuUsageCores: assetCores === null ? null : impact.share * assetCores,
    }
  }
  if (isLLMImpact(impact)) {
    const days = rangeHours(range) / HOURS_PER_DAY
    const perDay = (count: number | null) => count !== null && days > 0 ? count / days : null
    const outputTokenCount = impact.tokens.OUTPUT ?? null
    return {
      kind: 'llm',
      provider: impact.provider,
      model: impact.model,
      location: impact.location,
      inputTokenCount: impact.tokens.INPUT ?? null,
      cachedInputTokenCount: impact.tokens.CACHED_INPUT ?? null,
      outputTokenCount,
      outputTokensPerDay: perDay(outputTokenCount),
      requestCount: impact.requestCount,
      requestsPerDay: perDay(impact.requestCount),
      outputTokensPerRequest: outputTokenCount !== null && impact.requestCount > 0 ? outputTokenCount / impact.requestCount : null,
    }
  }
  return null
}
