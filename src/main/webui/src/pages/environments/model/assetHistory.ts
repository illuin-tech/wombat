import type { AssetHistory } from '@/services/api/environments'

const newestFirst = (a: { validFrom: string; id: number }, b: { validFrom: string; id: number }): number =>
  b.validFrom.localeCompare(a.validFrom) || b.id - a.id

/** The history newest first: the profiles, each with the ones inferred from it newest first, and the configurations. */
export function orderHistory(history: AssetHistory): AssetHistory {
  return {
    profiles: [...history.profiles]
      .sort(newestFirst)
      .map(profile => ({ ...profile, inferred: [...profile.inferred].sort(newestFirst) })),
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

/** A field a period set otherwise than the one before it, `null` for one it did not have. */
export interface FieldChange {
  path: string
  before: string | null
  after: string | null
}

/**
 * The fields `after` sets otherwise than `before`, by path (e.g. `models[0].location`), sorted. A list of plain values,
 * e.g. namespaces, is one field.
 */
export function fieldChanges(before: unknown, after: unknown): FieldChange[] {
  const old = flatten(before)
  const now = flatten(after)
  return [...new Set([...old.keys(), ...now.keys()])]
    .sort()
    .filter(path => old.get(path) !== now.get(path))
    .map(path => ({ path, before: old.get(path) ?? null, after: now.get(path) ?? null }))
}

function flatten(value: unknown, path = '', into = new Map<string, string>()): Map<string, string> {
  if (Array.isArray(value)) {
    if (value.every(item => item === null || typeof item !== 'object')) {
      if (path) into.set(path, `[${value.join(', ')}]`)
    } else {
      value.forEach((item, index) => flatten(item, `${path}[${index}]`, into))
    }
  } else if (value !== null && typeof value === 'object') {
    Object.entries(value).forEach(([key, item]) => flatten(item, path ? `${path}.${key}` : key, into))
  } else if (path) {
    into.set(path, String(value))
  }
  return into
}
