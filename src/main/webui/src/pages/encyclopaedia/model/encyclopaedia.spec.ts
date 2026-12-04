import { describe, expect, it } from 'vitest'
import type { VocabularyState } from '@/domain/term'
import type { GlossaryKey, MetadataValue } from '@/domain/term'
import { metadataEntries, metadataTags, metadataText, pageText, queryValue, typeCards, vocabularyTypes } from './encyclopaedia'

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

describe('metadataTags', () => {
  it('writes each tag as key: value, on one line', () => {
    expect(metadataTags({ provider: { type: 'term', term: 'boavizta:aws', format: 'server-provider-id' } }))
      .toEqual({ tags: [{ text: 'provider: boavizta:aws', title: 'provider: boavizta:aws', description: null }], more: 0 })
  })

  it('cuts a tag at 28 characters, keeping the whole of it as its title', () => {
    const { tags } = metadataTags({ 'hugging-face-id': text('meta-llama/Llama-3.1-405B-Instruct') })

    expect(tags[0].text).toHaveLength(28)
    expect(tags[0].text.endsWith('…')).toBe(true)
    expect(tags[0].title).toBe('hugging-face-id: meta-llama/Llama-3.1-405B-Instruct')
  })

  it('shows 3 tags at most within 56 characters, counting the others', () => {
    expect(metadataTags({ a: text('1'), b: text('2'), c: text('3'), d: text('4'), e: text('5') })).toMatchObject({ more: 2 })
    const price = (usd: number): MetadataValue => ({ type: 'price', money: { USD: usd } })
    expect(metadataTags({ 'context-length': { type: 'numeric', value: 1000000, unit: null }, 'input-price': price(3), 'cached-input-price': price(0.3), 'output-price': price(15) }))
      .toMatchObject({ tags: [{ text: 'context-length: 1,000,000' }, { text: 'input-price: 3 USD' }], more: 2 })
  })

  it('shows one tag however long', () => {
    expect(metadataTags({ warnings: { type: 'items', items: [text('The model architecture has not been released, expect lower precision.')] } }).tags).toHaveLength(1)
  })

  it('shows the keys of the glossary first, with their description', () => {
    const { tags } = metadataTags({ warnings: text('w'), architecture: text('moe') }, glossary)

    expect(tags.map(tag => tag.text)).toEqual(['architecture: moe', 'warnings: w'])
    expect(tags[0]).toMatchObject({ title: 'architecture: moe', description: 'How its parameters are used per token' })
    expect(tags[1].description).toBeNull()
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
