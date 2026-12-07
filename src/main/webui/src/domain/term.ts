import type { Money } from '@/domain/money'

/** A term a module knows, e.g. a model, with what its vocabulary says about it: what `api/terms` serves. */
export interface TermEntry {
  /** The format of its type, e.g. `model-id`. */
  format: string
  /** As written, which an asset property takes, e.g. `ecologits:llama3:8b`. */
  term: string
  /** The vocabulary of the module knowing it, e.g. `ecologits`. */
  vocabulary: string
  /** The term within its vocabulary, e.g. `llama3:8b`. */
  key: string
  /** A name to show, when the vocabulary gives one. */
  name: string | null
  /** The `wombat` term it links to, e.g. `wombat:qwen3-32b`; null when it links to none. */
  head: string | null
  /** What the vocabulary says about it, by the keys its module documents. */
  metadata: Record<string, MetadataValue>
}

/** A value of a term's metadata, told apart by its type; a unit is a symbol, e.g. `W`, and none on a count. */
export type MetadataValue =
  | { type: 'text'; value: string }
  | { type: 'numeric'; value: number; unit: string | null }
  | { type: 'numeric-range'; min: number; max: number; unit: string | null }
  | { type: 'flag'; value: boolean }
  | { type: 'price'; money: Money }
  | { type: 'time-span'; value: string }
  | { type: 'timestamp'; value: string }
  | { type: 'term'; term: string; format: string }
  | { type: 'items'; items: MetadataValue[] }

/** How an equivalent was found: the term itself, the same thing, or a variant of it one link away. */
export type EquivalentMatch = 'EXACT' | 'TRANSLATED' | 'APPROXIMATED'

/** A term naming the same model or thing as another, or a variant of it. */
export interface Equivalent {
  entry: TermEntry
  match: EquivalentMatch
  /** For a variant, how it relates, e.g. `snapshot`, `offering`; null otherwise. */
  relation: string | null
}

/** What `api/terms/equivalents` serves: the term, its `wombat` term, and its equivalents, the term itself first. */
export interface Equivalents {
  term: TermEntry
  head: string | null
  equivalents: Equivalent[]
}

/** A page of the terms matching a search, with how many match in all. */
export interface TermPage {
  total: number
  entries: TermEntry[]
}

/** A vocabulary a module declares, with what the catalog holds of it: what `api/terms/vocabularies` serves. */
export interface VocabularyState {
  vocabulary: string
  /** The full name of the module declaring it; null for `wombat`, which the reconciliation generates. */
  module: string | null
  /** How many terms it lists, none before its first listing. */
  total: number
  /** How many terms it lists of each term format, e.g. `model-id`. */
  counts: Record<string, number>
  /** When its terms were last listed, null before. */
  refreshedAt: string | null
  /** When its latest listing failed, its previous terms being kept; null when it succeeded. */
  failedAt: string | null
  /** Why its latest listing failed, null when it succeeded. */
  error: string | null
}

/* A term's grammar, as `Term` has it: the vocabulary is what comes before the first `:`, when it reads as a prefix */
const VOCABULARY_PREFIX = /^[a-z][a-z0-9-]*$/

/** A term as written, split into its vocabulary and key: none for a `wombat` term written bare. */
export function termParts(value: string): { vocabulary: string | null; key: string } {
  const colon = value.indexOf(':')
  const prefix = value.slice(0, colon)
  return colon > 0 && VOCABULARY_PREFIX.test(prefix) ? { vocabulary: prefix, key: value.slice(colon + 1) } : { vocabulary: null, key: value }
}

/** A metadata key the glossary defines for the terms of a format, whatever the vocabulary: what `api/terms/glossary` serves. */
export interface GlossaryKey {
  /** The format of the terms it describes, e.g. `model-id`. */
  format: string
  /** The metadata key, e.g. `input-price`. */
  key: string
  description: string
  /** The values it takes, empty when it isn't one of a known set. */
  choices: { key: string; description: string }[]
}

/** Whether a vocabulary, or a term as written, is Wombat's own: the terms the reconciliation generates. */
export function isWombat(value: string): boolean {
  return value === 'wombat' || value.startsWith('wombat:')
}
