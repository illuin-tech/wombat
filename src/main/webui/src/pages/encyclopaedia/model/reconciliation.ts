import type { Coverage, CoverageCategory } from '@/domain/termReconciliation'

/** A rule's settings in a line, e.g. `min-vocabularies 2 · words instruct, it`; empty when it has none. */
export function settingsText(settings: Readonly<Record<string, unknown>>): string {
  return Object.entries(settings).map(([key, value]) => `${key} ${valueText(value)}`).join(' · ')
}

function valueText(value: unknown): string {
  if (Array.isArray(value)) return [...value].map(valueText).sort().join(', ')
  if (value !== null && typeof value === 'object') return Object.entries(value).map(([key, item]) => `${key} → ${valueText(item)}`).sort().join(', ')
  if (typeof value === 'boolean') return value ? 'yes' : 'no'
  return String(value)
}

/** The coverage figures, in the order the bar stacks them. */
export const COVERAGE_CATEGORIES: readonly { category: CoverageCategory; label: string; description: string }[] = [
  { category: 'same', label: 'Same', description: 'Match a wombat term exactly.' },
  { category: 'snapshot', label: 'Snapshot', description: 'Match a dated release of a wombat term.' },
  { category: 'variant', label: 'Other variant', description: 'Match a variant of a wombat term: a tier, an offering, a copy or a product.' },
  { category: 'unlinked', label: 'Unlinked', description: 'Do not match a wombat term.' },
]

/** The segments of a vocabulary's coverage bar, as shares of its terms; the empty ones left out. */
export function coverageSegments(coverage: Coverage): { category: CoverageCategory; label: string; count: number; share: number }[] {
  return COVERAGE_CATEGORIES
    .map(({ category, label }) => ({ category, label, count: coverage[category], share: coverage.terms === 0 ? 0 : coverage[category] / coverage.terms }))
    .filter(segment => segment.count > 0)
}

/** A share as a whole percentage, at least 1 % when there is any. */
export function shareText(share: number): string {
  return share > 0 && share < 0.01 ? '<1 %' : `${Math.round(share * 100)} %`
}

/** How long a run took, e.g. `175 ms` or `1.2 s`. */
export function durationText(ms: number | null): string {
  if (ms === null) return 'Running'
  return ms < 1000 ? `${ms} ms` : `${(ms / 1000).toFixed(1)} s`
}

/** What an unlinked reason means, in plain words. */
export function unlinkedReasonText(reason: string): string {
  return UNLINKED_REASONS[reason] ?? reason
}

const UNLINKED_REASONS: Record<string, string> = {
  'single-vocabulary group': 'Found in one vocabulary only',
  excluded: 'Routers and moving aliases, never matched',
}
