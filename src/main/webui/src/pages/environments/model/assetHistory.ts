import type { AssetConfigChange, AssetProfilePeriod } from '@/services/api/environments'

const newestFirst = (a: AssetProfilePeriod, b: AssetProfilePeriod): number =>
  b.validFrom.localeCompare(a.validFrom) || b.id - a.id

/**
 * The periods of an asset newest first, each declared period followed by the periods inferred from it, newest first.
 * An inferred period whose declared period is missing comes last.
 */
export function orderProfilePeriods(periods: readonly AssetProfilePeriod[]): AssetProfilePeriod[] {
  const declared = periods.filter(period => period.kind === 'DECLARED').sort(newestFirst)
  const inferred = periods.filter(period => period.kind === 'INFERRED').sort(newestFirst)
  const declaredIds = new Set(declared.map(period => period.id))
  return [
    ...declared.flatMap(period => [period, ...inferred.filter(child => child.declaredId === period.id)]),
    ...inferred.filter(child => child.declaredId === null || !declaredIds.has(child.declaredId)),
  ]
}

const SUMMARY_LENGTH = 90

/** The properties of a profile on one line, e.g. `instanceType: c5a.4xlarge, location: FRA`; nested ones are counted. */
export function profileSummary(profile: unknown): string {
  if (profile === null || typeof profile !== 'object') return String(profile ?? '—')
  const entries = Array.isArray(profile) ? profile.map((value, index) => [String(index), value] as const) : Object.entries(profile)
  const text = entries.map(([key, value]) => `${key}: ${shortText(value)}`).join(', ')
  return text.length > SUMMARY_LENGTH ? `${text.slice(0, SUMMARY_LENGTH - 1)}…` : text || '{}'
}

function shortText(value: unknown): string {
  if (Array.isArray(value)) return `[${value.length}]`
  if (value !== null && typeof value === 'object') return '{…}'
  return String(value)
}

/** The simple name of an inferred profile's class. */
export function profileClassName(profileClass: string | null): string | null {
  return profileClass ? profileClass.slice(profileClass.lastIndexOf('.') + 1) : null
}

/** A field of the asset whose value a change set, `null` for a field it removed or did not have. */
export interface FieldChange {
  path: string
  before: string | null
  after: string | null
}

export interface ConfigChangeEntry {
  action: AssetConfigChange['action']
  /** A creation following a deletion: the asset came back. */
  recreated: boolean
  changedAt: string
  /** What differs from the previous change, none for the first one or a deletion. */
  fields: FieldChange[]
}

/**
 * The changes of an asset newest first, each with the fields it changed, read from the snapshots that follow each other.
 * A snapshot recorded before `disabled` was is taken as enabled.
 */
export function configChangeEntries(history: readonly AssetConfigChange[]): ConfigChangeEntry[] {
  const ordered = [...history].sort((a, b) => a.changedAt.localeCompare(b.changedAt))
  const entries = ordered.map((change, index): ConfigChangeEntry => {
    const previous = index > 0 ? ordered[index - 1] : null
    return {
      action: change.action,
      recreated: change.action === 'CREATE' && previous !== null,
      changedAt: change.changedAt,
      fields: previous && change.action !== 'DELETE' ? diff(fields(previous.snapshot), fields(change.snapshot)) : [],
    }
  })
  return entries.reverse()
}

/* The snapshot's fields by path; the definition's are named without their `data.` prefix, the asset's own fields winning */
function fields(snapshot: Record<string, unknown>): Map<string, string> {
  const flat = new Map<string, string>()
  const { data, ...own } = snapshot
  flatten(data, '', flat)
  flatten({ disabled: false, ...own }, '', flat)
  return flat
}

function flatten(value: unknown, path: string, into: Map<string, string>): void {
  if (Array.isArray(value)) {
    if (value.length === 0 && path) into.set(path, '[]')
    value.forEach((item, index) => flatten(item, `${path}[${index}]`, into))
  } else if (value !== null && typeof value === 'object') {
    const entries = Object.entries(value)
    if (entries.length === 0 && path) into.set(path, '{}')
    entries.forEach(([key, item]) => flatten(item, path ? `${path}.${key}` : key, into))
  } else if (path) {
    into.set(path, value === null || value === undefined ? 'null' : String(value))
  }
}

function diff(before: Map<string, string>, after: Map<string, string>): FieldChange[] {
  const paths = [...new Set([...before.keys(), ...after.keys()])].sort()
  return paths
    .filter(path => before.get(path) !== after.get(path))
    .map(path => ({ path, before: before.get(path) ?? null, after: after.get(path) ?? null }))
}
