import { describe, expect, it } from 'vitest'
import type { Equivalent, TermEntry, VocabularyState } from '@/domain/term'
import type { GlossaryKey, MetadataValue } from '@/domain/term'
import { equivalentGroups, metadataEntries, metadataText, pageText, queryValue, sortOptions, typeCards, vocabularyTypes } from './encyclopaedia'

const vocabulary = (name: string, counts: Record<string, number>): VocabularyState => ({
  vocabulary: name, module: `tech.illuin.wombat-module.${name}`, total: Object.values(counts).reduce((a, b) => a + b, 0), counts,
  refreshedAt: '2026-12-03T06:00:00Z', failedAt: null, error: null,
})

describe('typeCards', () => {
  it('counts each type, the vocabularies listing the most first, every type shown', () => {
    const cards = typeCards([vocabulary('ecologits', { 'model-id': 351, 'model-provider-id': 6 }), vocabulary('openrouter', { 'model-id': 369, 'model-provider-id': 59 })])

    expect(cards.map(card => card.label)).toEqual(['Models', 'Model providers', 'Cloud providers', 'Cloud instance types'])
    expect(cards[0]).toMatchObject({ total: 720, vocabularies: [{ vocabulary: 'openrouter', count: 369 }, { vocabulary: 'ecologits', count: 351 }] })
    expect(cards[2]).toMatchObject({ total: 0, vocabularies: [], more: [] })
  })

  it('shows four vocabularies on a card, the others as more', () => {
    const cards = typeCards(['a', 'b', 'c', 'd', 'e', 'f'].map((name, index) => vocabulary(name, { 'model-id': 10 - index })))

    expect(cards[0].total).toBe(45)
    expect(cards[0].vocabularies.map(counted => counted.vocabulary)).toEqual(['a', 'b', 'c', 'd'])
    expect(cards[0].more).toEqual([{ vocabulary: 'e', count: 6 }, { vocabulary: 'f', count: 5 }])
  })
})

describe('vocabularyTypes', () => {
  it('lists the types a vocabulary has terms of', () => {
    expect(vocabularyTypes(vocabulary('boavizta', { 'cloud-instance-id': 2331, 'server-provider-id': 5 })))
      .toEqual([{ format: 'server-provider-id', label: 'Cloud providers', count: 5 }, { format: 'cloud-instance-id', label: 'Cloud instance types', count: 2331 }])
    expect(vocabularyTypes(vocabulary('anthropic', {}))).toEqual([])
  })
})

const text = (value: string): MetadataValue => ({ type: 'text', value })

describe('metadataText', () => {
  it('writes each type of value on one line', () => {
    expect(metadataText(text('one\ntwo'))).toBe('one two')
    expect(metadataText({ type: 'numeric', value: 46700000000, unit: null })).toBe('46,700,000,000')
    expect(metadataText({ type: 'numeric', value: 0.4, unit: 'W' })).toBe('0.4 W')
    expect(metadataText({ type: 'numeric-range', min: 70, max: 405, unit: 'GB' })).toBe('70–405 GB')
    expect(metadataText({ type: 'flag', value: true })).toBe('yes')
    expect(metadataText({ type: 'price', money: { USD: 0.08 } })).toBe('0.08 USD')
    expect(metadataText({ type: 'time-span', value: 'PT5M' })).toBe('PT5M')
    expect(metadataText({ type: 'term', term: 'boavizta:aws', format: 'server-provider-id' })).toBe('boavizta:aws')
    expect(metadataText({ type: 'items', items: [text('a'), text('b')] })).toBe('a; b')
  })
})

const glossary: GlossaryKey[] = [
  { format: 'model-id', key: 'architecture', description: 'How its parameters are used per token', choices: [] },
  { format: 'model-id', key: 'context-length', description: 'Its context window', choices: [] },
  { format: 'model-id', key: 'input-price', description: 'The list price of a million uncached input tokens', choices: [] },
]

describe('metadataEntries', () => {
  it('lists the keys of the glossary first in its order, then the others in theirs', () => {
    const entries = metadataEntries({ variant: text('batch'), 'input-price': text('3'), router: text('no'), 'context-length': text('1') }, glossary)

    expect(entries.map(entry => entry.key)).toEqual(['context-length', 'input-price', 'variant', 'router'])
    expect(entries.map(entry => entry.description)).toEqual(['Its context window', 'The list price of a million uncached input tokens', null, null])
  })

  it('keeps the vocabulary order without a glossary', () => {
    expect(metadataEntries({ b: text('1'), a: text('2') }).map(entry => entry.key)).toEqual(['b', 'a'])
  })
})

describe('pageText', () => {
  it('says which rows are shown of how many', () => {
    expect(pageText(50, 50, 2331)).toBe('51–100 of 2,331')
    expect(pageText(0, 0, 0)).toBe('')
  })
})

describe('queryValue', () => {
  it('reads a single value, empty when absent', () => {
    expect(queryValue({ q: 'claude', v: ['a', 'b'] }, 'q')).toBe('claude')
    expect(queryValue({ v: ['a', 'b'] }, 'v')).toBe('a')
    expect(queryValue({}, 'q')).toBe('')
  })
})

describe('sortOptions', () => {
  it('offers the key, name and vocabulary, then the glossary keys of the format', () => {
    const options = sortOptions([{ format: 'model-id', key: 'input-price', description: '', choices: [] }])

    expect(options.map(option => option.value)).toEqual(['key', 'name', 'vocabulary', 'metadata.input-price'])
  })
})

describe('equivalentGroups', () => {
  const entry = (term: string): TermEntry => ({ format: 'model-id', term, vocabulary: term.split(':')[0], key: term.split(':')[1], name: null, head: 'qwen3-32b', metadata: {} })
  const equivalent = (term: string, match: Equivalent['match'], relation: string | null = null): Equivalent => ({ entry: entry(term), match, relation })

  it('sets the term itself aside, then the same terms, then the variants, a group only when it has some', () => {
    const groups = equivalentGroups([
      equivalent('modelsdev:alibaba/qwen3-32b', 'EXACT'),
      equivalent('hf:Qwen/Qwen3-32B', 'TRANSLATED'),
      equivalent('openmodels:groq/qwen3-32b', 'APPROXIMATED', 'offering'),
    ])

    expect(groups.map(group => [group.label, group.equivalents.map(e => e.entry.term)])).toEqual([
      ['Same as', ['hf:Qwen/Qwen3-32B']],
      ['Variants', ['openmodels:groq/qwen3-32b']],
    ])
    expect(equivalentGroups([equivalent('hf:x', 'EXACT')])).toEqual([])
  })
})
