import type { AssetSampling, PushedAsset, PushedWindow, WorkerHealth, WorkerStatus } from '@/domain/worker'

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

/** Its assets whose last metrics pushed were lost: those saved again since are fine. */
export function lostAssets(worker: WorkerStatus): PushedAsset[] {
  return worker.pushedAssets.filter(asset => asset.lastLostAt && (!asset.lastSavedAt || Date.parse(asset.lastLostAt) >= Date.parse(asset.lastSavedAt)))
}

/** An asset with how it is sampled and what was pushed for it: `null` when a worker does not tell the first, or pushed nothing. */
export interface WorkerAsset {
  environment: string
  asset: string
  type: string
  sampling: AssetSampling | null
  pushed: PushedAsset | null
}

/** The assets a worker samples or pushed, those with something to fix first: paged, they would be missed further down. */
export function workerAssets(worker: WorkerStatus): WorkerAsset[] {
  const key = (asset: { environment: string; asset: string }) => `${asset.environment} ${asset.asset}`
  const sampling = new Map((worker.info?.sampling ?? []).map(asset => [key(asset), asset]))
  const pushed = new Map(worker.pushedAssets.map(asset => [key(asset), asset]))
  const lost = new Set(lostAssets(worker).map(key))
  const toFix = (asset: WorkerAsset) => Number(asset.sampling?.stalled ?? false) * 2 + Number(lost.has(key(asset)))
  return [...new Map<string, AssetSampling | PushedAsset>([...sampling, ...pushed])]
    .map(([id, { environment, asset, type }]) => ({ environment, asset, type, sampling: sampling.get(id) ?? null, pushed: pushed.get(id) ?? null }))
    .sort((a, b) => toFix(b) - toFix(a))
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

/** `good` when all its series were saved, `warn` when some were lost, `bad` when all were. */
export function pushTone(push: PushedWindow): 'good' | 'warn' | 'bad' {
  if (push.lost === 0) return 'good'
  return push.saved > 0 ? 'warn' : 'bad'
}

/** The series of a push, saved or lost. */
export function pushSeries(push: PushedWindow): number {
  return push.saved + push.lost
}
