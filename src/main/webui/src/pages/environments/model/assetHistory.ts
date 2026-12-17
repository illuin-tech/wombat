import type { AssetHistoryEntry } from '@/services/api/environments'

const SUMMARY_LENGTH = 90

const ACTIONS: Record<AssetHistoryEntry['action'], string> = { CREATE: 'Created', UPDATE: 'Updated', DELETE: 'Deleted' }

/** A change on one line, e.g. `Updated: settings.namespaces, profile.location`. */
export function changeSummary(entry: AssetHistoryEntry): string {
  const paths = entry.changes.map(change => change.path).join(', ')
  const text = paths ? `${ACTIONS[entry.action]}: ${paths}` : ACTIONS[entry.action]
  return text.length > SUMMARY_LENGTH ? `${text.slice(0, SUMMARY_LENGTH - 1)}…` : text
}

/** A value of a field as the history shows it, `—` for none. */
export function fieldText(value: unknown): string {
  if (value === null || value === undefined) return '—'
  return typeof value === 'string' ? value : JSON.stringify(value)
}
