import { formatTimeAgo } from '@vueuse/core'
import type { WorkerStatus } from '@/domain/worker'
import { lostAssets, moduleName, modulesMissingHere, stalledAssets } from '@/pages/workers/model/workerHealth'

/** An error makes the worker failing, a warning does not: it works, but the aggregator leaves out some of its metrics. */
export type IssueLevel = 'error' | 'warning'

export interface WorkerIssue {
  level: IssueLevel
  kind: 'Declaration' | 'Sampling' | 'Modules' | 'Metrics'
  text: string
  items?: string[]
}

export function plural(count: number, noun: string): string {
  return `${count} ${noun}${count === 1 ? '' : 's'}`
}

export function ago(at: string, now: Date): string {
  return formatTimeAgo(new Date(at), {}, now)
}

/** How many issues there are of each level, errors first, leaving out a level with none. */
export function issueCounts(issues: readonly WorkerIssue[]): { level: IssueLevel; label: string }[] {
  return (['error', 'warning'] as IssueLevel[])
    .map(level => ({ level, count: issues.filter(issue => issue.level === level).length }))
    .filter(entry => entry.count > 0)
    .map(({ level, count }) => ({ level, label: plural(count, level) }))
}

/** What is wrong with a worker, one entry per kind, errors first: its row counts them, its details tell them. */
export function workerIssues(worker: WorkerStatus, now: Date): WorkerIssue[] {
  const issues: WorkerIssue[] = []
  const { declarationError } = worker
  const stalled = stalledAssets(worker)
  const missing = modulesMissingHere(worker)
  const lost = lostAssets(worker)
  if (declarationError)
    issues.push({ level: 'error', kind: 'Declaration', text: `Failed ${ago(declarationError.at, now)}: ${declarationError.message}` })
  if (stalled.length > 0)
    issues.push({ level: 'error', kind: 'Sampling', text: `${plural(stalled.length, 'asset')} not sampled lately: ${stalled.map(asset => asset.asset).join(', ')}. The worker's logs tell why.` })
  if (missing.length > 0)
    issues.push({ level: 'warning', kind: 'Modules', text: `${plural(missing.length, 'module')} not active on the aggregator: ${missing.map(moduleName).join(', ')}. Their metrics are skipped, enable them in Settings > Modules.` })
  if (lost.length > 0)
    issues.push({ level: 'warning', kind: 'Metrics', text: `Not saved for ${plural(lost.length, 'asset')}:`, items: lost.map(asset => `${asset.asset}, ${ago(asset.lastLostAt!, now)}: ${asset.reason}`) })
  return issues
}
