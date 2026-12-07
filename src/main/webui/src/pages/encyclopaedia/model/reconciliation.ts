import type { Coverage, CoverageCategory, ReconciliationRule, RuleStage } from '@/domain/termReconciliation'

/** The stages of a pipeline, in the order they run, with what each does. */
export const STAGES: readonly { stage: RuleStage; label: string; description: string }[] = [
  { stage: 'SORT', label: 'Sort', description: 'Set aside terms that are not models of their own: routers, moving aliases, tiers, offerings and copies.' },
  { stage: 'GUARD', label: 'Guard', description: 'Keep terms apart when their details show they are different models.' },
  { stage: 'GROUP', label: 'Group', description: 'Group the terms that name the same model.' },
  { stage: 'ANCHOR', label: 'Anchor', description: 'Create a wombat term for each group found in enough vocabularies.' },
  { stage: 'LINK', label: 'Link', description: 'Match each term to its wombat term, as the same model or a variant.' },
  { stage: 'CHECK', label: 'Check', description: 'Flag anything worth a closer look.' },
]

/** The rules of a pipeline by stage, each stage holding its rules in the order they ran. */
export function stageGroups(rules: readonly ReconciliationRule[]): { stage: RuleStage; label: string; description: string; rules: ReconciliationRule[] }[] {
  return STAGES
    .map(stage => ({ ...stage, rules: rules.filter(rule => rule.stage === stage.stage) }))
    .filter(group => group.rules.length > 0)
}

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
