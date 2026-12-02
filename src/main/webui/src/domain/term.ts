/** A term a module knows, e.g. a model: what `api/terms` serves. */
export interface TermEntry {
  /** As written, which an asset property takes, e.g. `ecologits:llama3:8b`. */
  term: string
  /** The vocabulary of the module knowing it, e.g. `ecologits`. */
  vocabulary: string
  /** The term within its vocabulary, e.g. `llama3:8b`. */
  key: string
}

/* A term's grammar, as `Term` has it: the vocabulary is what comes before the first `:`, when it reads as a prefix */
const VOCABULARY_PREFIX = /^[a-z][a-z0-9-]*$/

/** A term as written, split into its vocabulary and key: none for a `wombat` term written bare. */
export function termParts(value: string): { vocabulary: string | null; key: string } {
  const colon = value.indexOf(':')
  const prefix = value.slice(0, colon)
  return colon > 0 && VOCABULARY_PREFIX.test(prefix) ? { vocabulary: prefix, key: value.slice(colon + 1) } : { vocabulary: null, key: value }
}
