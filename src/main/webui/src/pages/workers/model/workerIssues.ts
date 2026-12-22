import { formatTimeAgo } from '@vueuse/core'
import type { WorkerStatus } from '@/domain/worker'
import { moduleName, modulesMissingHere, stalledAssets } from '@/pages/workers/model/workerHealth'

export interface WorkerIssue {
  kind: 'Declaration' | 'Sampling' | 'Modules' | 'Last push'
  text: string
  items?: string[]
}

export function plural(count: number, noun: string): string {
  return `${count} ${noun}${count === 1 ? '' : 's'}`
}

export function ago(at: string, now: Date): string {
  return formatTimeAgo(new Date(at), {}, now)
}

/** What is wrong with a worker, one entry per kind: its row counts them, its details tell them. */
export function workerIssues(worker: WorkerStatus, now: Date): WorkerIssue[] {
  const issues: WorkerIssue[] = []
  const { declarationError } = worker
  const stalled = stalledAssets(worker)
  const missing = modulesMissingHere(worker)
  const skipped = worker.push?.errors ?? []
  if (declarationError)
    issues.push({ kind: 'Declaration', text: `Failed ${ago(declarationError.at, now)}: ${declarationError.message}` })
  if (stalled.length > 0)
    issues.push({ kind: 'Sampling', text: `${plural(stalled.length, 'asset')} not sampled lately: ${stalled.map(asset => asset.asset).join(', ')}. The worker's logs tell why.` })
  if (missing.length > 0)
    issues.push({ kind: 'Modules', text: `${plural(missing.length, 'module')} not active on the aggregator: ${missing.map(moduleName).join(', ')}. Their metrics are skipped, enable them in Settings > Modules.` })
  if (skipped.length > 0)
    issues.push({ kind: 'Last push', text: `${plural(skipped.length, 'asset')} skipped`, items: skipped.map(error => `${error.assetId}: ${error.reason} (${plural(error.count, 'metric')})`) })
  return issues
}
