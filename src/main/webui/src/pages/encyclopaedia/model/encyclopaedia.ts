import type { LocationQuery, RouteLocationRaw } from 'vue-router'
import { termParts, type GlossaryKey, type MetadataValue, type VocabularyState } from '@/domain/term'
import { asUserDate, moneyText } from '@/services/format/formatters'

/** A type of term, by the format of the properties holding it. */
export interface TermType {
  format: string
  label: string
}

/** The types the Encyclopaedia shows, in its order. */
export const TERM_TYPES: readonly TermType[] = [
  { format: 'model-id', label: 'Models' },
  { format: 'model-provider-id', label: 'Model providers' },
  { format: 'server-provider-id', label: 'Cloud providers' },
  { format: 'cloud-instance-id', label: 'Cloud instance types' },
]

export const PAGE_SIZE = 50

export function termType(format: string): TermType | undefined {
  return TERM_TYPES.find(type => type.format === format)
}

/** How many vocabularies a card shows, the others summed up as `+n` so that the card keeps its size. */
const CARD_VOCABULARIES = 4

/**
 * A type's card: how many terms it has, and how many each vocabulary lists, the largest first; the vocabularies past
 * the card's room are in `more`.
 */
export interface TypeCard extends TermType {
  total: number
  vocabularies: { vocabulary: string; count: number }[]
  more: { vocabulary: string; count: number }[]
}

export function typeCards(vocabularies: readonly VocabularyState[]): TypeCard[] {
  return TERM_TYPES.map(type => {
    const counted = vocabularies
      .map(state => ({ vocabulary: state.vocabulary, count: state.counts[type.format] ?? 0 }))
      .filter(counted => counted.count > 0)
      .sort((a, b) => b.count - a.count)
    return {
      ...type,
      total: counted.reduce((sum, counted) => sum + counted.count, 0),
      vocabularies: counted.slice(0, CARD_VOCABULARIES),
      more: counted.slice(CARD_VOCABULARIES),
    }
  })
}

/** The types a vocabulary lists terms of, with how many, in the Encyclopaedia's order. */
export function vocabularyTypes(state: VocabularyState): (TermType & { count: number })[] {
  return TERM_TYPES
    .map(type => ({ ...type, count: state.counts[type.format] ?? 0 }))
    .filter(type => type.count > 0)
}

export interface MetadataTag {
  text: string
  title: string
  /** What the glossary says its key means, none for a key only its vocabulary has. */
  description: string | null
}

const TAG_LENGTH = 28
const TAGS = 3
const TAGS_LENGTH = 56

const NUMBER = new Intl.NumberFormat('en-US', { maximumFractionDigits: 6 })

/** A metadata value on one line, e.g. `200 W`, `70,000,000,000–405,000,000,000`, `3 USD`. */
export function metadataText(value: MetadataValue): string {
  const withUnit = (text: string, unit: string | null) => unit ? `${text} ${unit}` : text
  switch (value.type) {
    case 'text': return value.value.replace(/\n/g, ' ')
    case 'numeric': return withUnit(NUMBER.format(value.value), value.unit)
    case 'numeric-range': return withUnit(`${NUMBER.format(value.min)}–${NUMBER.format(value.max)}`, value.unit)
    case 'flag': return value.value ? 'yes' : 'no'
    case 'price': return moneyText(value.money)
    case 'time-span': return value.value
    case 'timestamp': return asUserDate(value.value)
    case 'term': return value.term
    case 'items': return value.items.map(metadataText).join('; ')
  }
}

/** A metadata key and value, with what the glossary says the key means: none for a key only its vocabulary has. */
export interface MetadataEntry {
  key: string
  value: MetadataValue
  description: string | null
}

/** A term's metadata, the keys the glossary of its format defines first, in the glossary's order, then the others, in theirs. */
export function metadataEntries(metadata: Readonly<Record<string, MetadataValue>>, glossary: readonly GlossaryKey[] = []): MetadataEntry[] {
  const defined = glossary
    .filter(entry => Object.hasOwn(metadata, entry.key))
    .map(entry => ({ key: entry.key, value: metadata[entry.key], description: entry.description }))
  const keys = new Set(defined.map(entry => entry.key))
  const others = Object.entries(metadata)
    .filter(([key]) => !keys.has(key))
    .map(([key, value]) => ({ key, value, description: null }))
  return [...defined, ...others]
}

/** A list's metadata on one line: at most 3 `key: value` tags of 28 characters within 56, the rest counted apart. */
export function metadataTags(metadata: Readonly<Record<string, MetadataValue>>, glossary: readonly GlossaryKey[] = []): { tags: MetadataTag[]; more: number } {
  const entries = metadataEntries(metadata, glossary)
  const tags: MetadataTag[] = []
  let used = 0
  for (const { key, value, description } of entries) {
    const flat = `${key}: ${metadataText(value)}`
    const text = flat.length > TAG_LENGTH ? `${flat.slice(0, TAG_LENGTH - 1)}…` : flat
    if (tags.length === TAGS || (tags.length > 0 && used + text.length > TAGS_LENGTH)) break
    tags.push({ text, title: flat, description })
    used += text.length
  }
  return { tags, more: entries.length - tags.length }
}

/** A term's page in the Encyclopaedia: its details open, and its list narrowed to its vocabulary and key, so that it shows among the first rows. */
export function termLocation(format: string, term: string): RouteLocationRaw {
  const { vocabulary, key } = termParts(term)
  return { name: 'encyclopaedia-type', params: { format }, query: { term, q: key, ...(vocabulary ? { vocabulary } : {}) } }
}

/** The rows a page shows, as `1–50 of 720`. */
export function pageText(offset: number, shown: number, total: number): string {
  return total === 0 ? '' : `${offset + 1}–${offset + shown} of ${total.toLocaleString('en-US')}`
}

/** A query parameter's single value, empty when absent. */
export function queryValue(query: LocationQuery, name: string): string {
  const value = query[name]
  return (Array.isArray(value) ? value[0] : value) ?? ''
}
