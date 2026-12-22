import type { AssetFieldChange, AssetHistoryEntry, ResolvedProfileEntry } from '@/services/api/environments'

const SUMMARY_LENGTH = 90

const ACTIONS: Record<AssetHistoryEntry['action'], string> = { CREATE: 'Created', UPDATE: 'Updated', DELETE: 'Deleted' }

/** A change on one line, e.g. `Updated: settings.namespaces, profile.location`. */
export function changeSummary(entry: AssetHistoryEntry): string {
  return summary(ACTIONS[entry.action], entry.changes)
}

/** A resolved profile on one line, e.g. `Inferred from nodes: profile.instanceType`, or the edit a gap follows. */
export function resolvedSummary(entry: ResolvedProfileEntry): string {
  if (entry.profile === null || entry.origin === null)
    return 'Declared profile edited: nothing resolved from it yet'
  return summary(entry.origin.label, entry.changes ?? [])
}

function summary(head: string, changes: AssetFieldChange[]): string {
  const paths = changes.map(change => change.path).join(', ')
  const text = paths ? `${head}: ${paths}` : head
  return text.length > SUMMARY_LENGTH ? `${text.slice(0, SUMMARY_LENGTH - 1)}…` : text
}

/** A value of a field as the history shows it, `—` for none. */
export function fieldText(value: unknown): string {
  if (value === null || value === undefined) return '—'
  return typeof value === 'string' ? value : JSON.stringify(value)
}
