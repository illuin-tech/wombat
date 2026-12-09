import type { AssetHistory } from '@/services/api/environments'

const newestFirst = (a: { validFrom: string; id: number }, b: { validFrom: string; id: number }): number =>
  b.validFrom.localeCompare(a.validFrom) || b.id - a.id

/** The history newest first: the profiles, and the configurations. */
export function orderHistory(history: AssetHistory): AssetHistory {
  return {
    profiles: [...history.profiles].sort(newestFirst),
    configurations: [...history.configurations].sort(newestFirst),
  }
}

const SUMMARY_LENGTH = 90

/** The properties of a profile or a configuration on one line, e.g. `instanceType: c5a.4xlarge, location: FRA`; nested ones are counted. */
export function profileSummary(profile: unknown): string {
  if (profile === null || typeof profile !== 'object') return String(profile ?? '—')
  const entries = Array.isArray(profile) ? profile.map((value, index) => [String(index), value] as const) : Object.entries(profile)
  const text = entries.map(([key, value]) => `${key}: ${shortText(value)}`).join(', ')
  return text.length > SUMMARY_LENGTH ? `${text.slice(0, SUMMARY_LENGTH - 1)}…` : text || '{}'
}

/* A list of plain values is shown as is, e.g. namespaces; one of objects is counted */
function shortText(value: unknown): string {
  if (Array.isArray(value)) return value.every(item => item === null || typeof item !== 'object') ? `[${value.join(', ')}]` : `[${value.length}]`
  if (value !== null && typeof value === 'object') return '{…}'
  return String(value)
}
