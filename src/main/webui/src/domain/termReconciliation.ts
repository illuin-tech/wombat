/** What a reconciliation run made of one format, in figures. */
export interface FormatKpis {
  format: string
  terms: number
  anchors: number
  variantAnchors: number
  /** The listed terms no wombat term holds. */
  unlinked: number
  /** The flags of severity `WARN`. */
  warnings: number
  /** The terms listed, unlisted ones aside. */
  listed: number
  /** Those matching a wombat term, as the same thing or a variant. */
  matched: number
  coverage: Coverage[]
}

/** How the listed terms of one vocabulary resolve. */
export interface Coverage {
  vocabulary: string
  terms: number
  /** The same as a wombat term. */
  same: number
  /** A snapshot of one. */
  snapshot: number
  /** Another variant of one: a tier, an offering, a copy, a product. */
  variant: number
  /** Held by no wombat term. */
  unlinked: number
}

/** Which of a vocabulary's terms a coverage figure counts. */
export type CoverageCategory = 'same' | 'snapshot' | 'variant' | 'unlinked'

/** A reconciliation run, with high-level figures only. */
export interface ReconciliationRun {
  startedAt: string
  finishedAt: string | null
  durationMs: number | null
  error: string | null
  added: number
  moved: number
  kept: number
  retired: number
  kpis: FormatKpis[]
}

export type RuleStage = 'SORT' | 'GUARD' | 'GROUP' | 'ANCHOR' | 'LINK' | 'CHECK'

/** A stage of a pipeline, with its rules in the order they ran. */
export interface PipelineStage {
  stage: RuleStage
  label: string
  description: string
  rules: ReconciliationRule[]
}

/** A rule of a pipeline, as the latest run ran it. */
export interface ReconciliationRule {
  id: string
  name: string
  description: string
  settings: Record<string, unknown>
  /** How many terms and anchors it applied to. */
  applied: number
}

/** Something a rule found worth a look. */
export interface ReconciliationFlag {
  rule: string
  category: string
  severity: 'INFO' | 'WARN'
  note: string
  terms: string[]
  /** Keys of the anchors it is about. */
  anchors: string[]
}

/** What `api/terms/reconciliation` serves: the latest run and the pipeline of each format. */
export interface Reconciliation {
  run: ReconciliationRun
  /** Each format's stages, in the order they ran. */
  pipelines: { format: string; stages: PipelineStage[] }[]
}

/** A category of the latest run's flags, with how many it holds. */
export interface FlagCategory {
  category: string
  /** The highest of its flags'. */
  severity: 'INFO' | 'WARN'
  count: number
}

/** A page of what the rules of the latest run flagged. */
export interface ReconciliationFlags {
  total: number
  flags: ReconciliationFlag[]
}

/** A page of what a rule applied to. */
export interface RuleTerms {
  rule: ReconciliationRule
  total: number
  targets: { target: string; why: string }[]
}

/** A page of the terms a coverage figure counts, with their link. */
export interface CoveredTerms {
  total: number
  terms: { term: string; name: string | null; head: string | null; relation: string | null; placedBy: PlacedBy[] }[]
}

/** A top anchor's graph. */
export interface AnchorGraph {
  root: string
  nodes: GraphNode[]
  edges: GraphEdge[]
  flags: ReconciliationFlag[]
}

export interface GraphNode {
  term: string
  vocabulary: string
  key: string
  name: string | null
  /** Whether it is a wombat term. */
  anchor: boolean
}

export interface GraphEdge {
  term: string
  head: string
  kind: 'same' | 'variant'
  relation: string | null
  /** The rules that placed it, the one that joined its term to its group first. */
  placedBy: PlacedBy[]
}

/** A rule that placed a link, with what it says of it. */
export interface PlacedBy {
  rule: string
  why: string
}

/** A page of the runs, latest first. */
export interface ReconciliationHistory {
  total: number
  runs: ReconciliationRun[]
}
