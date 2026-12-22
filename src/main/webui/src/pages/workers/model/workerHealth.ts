import type { AssetSampling, PushSummary, WorkerHealth, WorkerStatus } from '@/domain/worker'

export const HEALTH_LABELS: Record<WorkerHealth, string> = {
  HEALTHY: 'Healthy',
  FAILING: 'Failing',
  LATE: 'Late',
  SILENT: 'Silent',
}

/** The `status-chip` tone of each health. */
export const HEALTH_TONES: Record<WorkerHealth, 'good' | 'warn' | 'bad' | 'critical'> = {
  HEALTHY: 'good',
  FAILING: 'critical',
  LATE: 'warn',
  SILENT: 'bad',
}

export const HEALTH_HINTS: Record<WorkerHealth, string> = {
  HEALTHY: 'It declared its environments in the last 3 minutes.',
  FAILING: 'Its declarations do not get through, or it fails to sample some of its assets: its logs tell why.',
  LATE: 'No call for over 3 minutes, though it declares its environments every minute.',
  SILENT: 'No call for over 15 minutes: it is likely down, or cannot reach the aggregator.',
}

/** How many workers have each health, worst first, leaving out those none has. */
export function healthCounts(workers: readonly WorkerStatus[]): { health: WorkerHealth; count: number }[] {
  return (['SILENT', 'LATE', 'FAILING', 'HEALTHY'] as WorkerHealth[])
    .map(health => ({ health, count: workers.filter(worker => worker.health === health).length }))
    .filter(entry => entry.count > 0)
}

/** The modules active on the worker but not on the aggregator: their metrics are skipped when pushed. */
export function modulesMissingHere(worker: WorkerStatus): string[] {
  return (worker.info?.modules ?? []).filter(module => module.active && !module.activeHere).map(module => module.type)
}

/** Whether the worker told a version other than the aggregator's. */
export function versionDiffers(worker: WorkerStatus, aggregatorVersion: string | null | undefined): boolean {
  return !!worker.info && !!aggregatorVersion && worker.info.version !== aggregatorVersion
}

/** The last part of a module's type name, e.g. `kubernetes-api` for `tech.illuin.wombat-module.kubernetes-api`. */
export function moduleName(type: string): string {
  return type.slice(type.lastIndexOf('.') + 1)
}

/** Its assets not sampled for long, e.g. as their source fails: the worker's logs tell why. */
export function stalledAssets(worker: WorkerStatus): AssetSampling[] {
  return (worker.info?.sampling ?? []).filter(asset => asset.stalled)
}

/** A sampling interval in seconds, e.g. `10s`, `5min`, `1h 30min`. */
export function formatEvery(seconds: number): string {
  if (seconds < 60) return `${seconds}s`
  const hours = Math.floor(seconds / 3600)
  const minutes = Math.floor((seconds % 3600) / 60)
  const rest = seconds % 60
  return [hours ? `${hours}h` : '', minutes ? `${minutes}min` : '', rest ? `${rest}s` : ''].filter(Boolean).join(' ')
}

/** How far back the aggregator keeps the pushes and changes of health of a worker. */
export const HISTORY_MS = 6 * 3600_000

export interface HealthSegment { start: number; end: number; health: WorkerHealth }

/** The health of a worker over `[now - windowMs, now]`, as segments in epoch ms, each change holding until the next. */
export function healthSegments(worker: WorkerStatus, now: number, windowMs = HISTORY_MS): HealthSegment[] {
  const from = now - windowMs
  const changes = worker.healthHistory ?? []
  return changes
    .map((change, index) => ({
      start: Math.max(from, Date.parse(change.since)),
      end: index + 1 < changes.length ? Date.parse(changes[index + 1].since) : now,
      health: change.health,
    }))
    .filter(segment => segment.end > segment.start && segment.end > from)
}

/** `good` when all its series were saved, `warn` when some were skipped, `bad` when all were. */
export function pushTone(push: PushSummary): 'good' | 'warn' | 'bad' {
  if (push.skipped === 0) return 'good'
  return push.saved > 0 ? 'warn' : 'bad'
}

/** The series of a push, saved or skipped. */
export function pushSeries(push: PushSummary): number {
  return push.saved + push.skipped
}
