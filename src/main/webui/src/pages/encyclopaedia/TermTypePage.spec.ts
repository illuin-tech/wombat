import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import type { GlossaryKey, TermEntry, VocabularyState } from '@/domain/term'
import { browseTerms, fetchEquivalents, fetchGlossary, fetchTermEntry, fetchVocabularies } from '@/services/api/terms'
import { fetchAnchorGraph } from '@/services/api/termReconciliation'
import TermTypePage from './TermTypePage.vue'

vi.mock('@/services/api/terms', () => ({ browseTerms: vi.fn(), fetchTermEntry: vi.fn(), fetchEquivalents: vi.fn(), fetchVocabularies: vi.fn(), fetchGlossary: vi.fn() }))
vi.mock('@/services/api/termReconciliation', () => ({ fetchAnchorGraph: vi.fn() }))

const glossary: GlossaryKey[] = [
  { format: 'model-id', key: 'base-model', description: 'The model this entry is a form of', choices: [] },
  { format: 'model-id', key: 'architecture', description: 'How its parameters are used per token', choices: [] },
  { format: 'cloud-instance-id', key: 'warnings', description: 'Not a model key', choices: [] },
]

const vocabularies: VocabularyState[] = [
  { vocabulary: 'openrouter', module: 'tech.illuin.wombat-module.llm-openrouter', total: 428, counts: { 'model-id': 369, 'model-provider-id': 59 }, refreshedAt: null, failedAt: null, error: null },
  { vocabulary: 'boavizta', module: 'tech.illuin.wombat-module.boavizta', total: 5, counts: { 'server-provider-id': 5 }, refreshedAt: null, failedAt: null, error: null },
  { vocabulary: 'ecologits', module: 'tech.illuin.wombat-module.ecologits', total: 357, counts: { 'model-id': 351, 'model-provider-id': 6 }, refreshedAt: null, failedAt: null, error: null },
]
const sonnet: TermEntry = {
  format: 'model-id', term: 'openrouter:anthropic/claude-4.5-sonnet-20250929', vocabulary: 'openrouter', key: 'anthropic/claude-4.5-sonnet-20250929',
  name: 'Anthropic: Claude Sonnet 4.5', head: 'wombat:claude-sonnet-4.5',
  metadata: {
    'context-length': { type: 'numeric', value: 1000000, unit: null },
    'input-price': { type: 'price', money: { USD: 3 } },
    'output-price': { type: 'price', money: { USD: 15 } },
  },
}
const fable: TermEntry = {
  format: 'model-id', term: 'ecologits:claude-fable-5', vocabulary: 'ecologits', key: 'claude-fable-5', name: null, head: 'wombat:claude-fable-5',
  metadata: {
    architecture: { type: 'text', value: 'moe' },
    'base-model': { type: 'term', term: 'ecologits:claude-fable-4', format: 'model-id' },
    warnings: { type: 'items', items: [{ type: 'text', value: 'Architecture not released' }, { type: 'text', value: 'Multimodal' }] },
  },
}

let wrapper: VueWrapper
let router: Router

async function render(path: string): Promise<void> {
  router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/encyclopaedia', name: 'encyclopaedia', component: { template: '<div />' } },
      { path: '/encyclopaedia/:format', name: 'encyclopaedia-type', component: TermTypePage },
    ],
  })
  await router.push(path)
  wrapper = mount({ template: '<RouterView />' }, { global: { plugins: [router] }, attachTo: document.body })
  await flushPromises()
}

beforeEach(() => {
  vi.mocked(fetchVocabularies).mockResolvedValue(vocabularies)
  vi.mocked(browseTerms).mockResolvedValue({ total: 120, entries: [fable, sonnet] })
  vi.mocked(fetchTermEntry).mockResolvedValue(fable)
  vi.mocked(fetchGlossary).mockResolvedValue([])
  vi.mocked(fetchEquivalents).mockResolvedValue({
    term: fable, head: 'claude-fable-5', equivalents: [
      { entry: fable, match: 'EXACT', relation: null },
      { entry: { ...sonnet, term: 'modelsdev:anthropic/claude-fable-5', vocabulary: 'modelsdev', key: 'anthropic/claude-fable-5' }, match: 'TRANSLATED', relation: null },
      { entry: sonnet, match: 'APPROXIMATED', relation: 'snapshot' },
    ],
  })
})

afterEach(() => {
  wrapper.unmount()
  document.body.innerHTML = ''
  vi.clearAllMocks()
})

describe('TermTypePage', () => {
  it('lists a page of the terms of its type, from the query', async () => {
    await render('/encyclopaedia/model-id?q=claude&vocabulary=ecologits&offset=50')

    expect(browseTerms).toHaveBeenCalledWith({ format: 'model-id', vocabulary: 'ecologits', query: 'claude', sort: 'key', descending: false, offset: 50, limit: 50 })
    expect(wrapper.find('h2').text()).toBe('Models')
    expect(wrapper.findAll('.term-key').map(key => key.text())).toEqual(['claude-fable-5', 'anthropic/claude-4.5-sonnet-20250929'])
    expect(wrapper.find('.encyclopaedia-pager').text()).toContain('51–52 of 120')
    expect(wrapper.find('thead').text()).not.toContain('Metadata')
  })

  it('offers the vocabularies listing terms of its type', async () => {
    await render('/encyclopaedia/model-id')

    expect(wrapper.findAll('#vocabularyFilter option').map(option => option.text())).toEqual(['All vocabularies', 'openrouter', 'ecologits'])
  })

  it('pages forward and back through the query', async () => {
    await render('/encyclopaedia/model-id')

    const [previous, next] = wrapper.findAll('.encyclopaedia-pager button')
    expect(previous.attributes('disabled')).toBeDefined()
    await next.trigger('click')
    await flushPromises()

    expect(router.currentRoute.value.query).toEqual({ offset: '50' })
    expect(browseTerms).toHaveBeenLastCalledWith({ format: 'model-id', vocabulary: '', query: '', sort: 'key', descending: false, offset: 50, limit: 50 })
  })

  it('shows the details of the term in the query, with each metadata value as its type has it', async () => {
    await render('/encyclopaedia/model-id?term=ecologits:claude-fable-5')

    expect(fetchTermEntry).toHaveBeenCalledWith('model-id', 'ecologits:claude-fable-5')
    const details = wrapper.find('.term-details')
    expect(details.find('.term-details-key').text()).toBe('claude-fable-5')
    expect(details.text()).toContain('tech.illuin.wombat-module.ecologits')
    expect(details.findAll('dt code').map(key => key.text())).toEqual(['architecture', 'base-model', 'warnings'])
    expect(details.find('.term-details-value a').attributes('href')).toBe('/encyclopaedia/model-id?term=ecologits:claude-fable-4&q=claude-fable-4&vocabulary=ecologits')
    expect(details.findAll('.term-details-item').map(item => item.text())).toEqual(['Architecture not released', 'Multimodal'])
    expect(wrapper.find('tr.selected .term-key').text()).toBe('claude-fable-5')
  })

  it('shows the wombat term of the term and its equivalents, the same apart from the variants, each a link', async () => {
    await render('/encyclopaedia/model-id?term=ecologits:claude-fable-5')

    expect(fetchEquivalents).toHaveBeenCalledWith('model-id', 'ecologits:claude-fable-5')
    const details = wrapper.find('.term-details')
    expect(details.text()).toContain('Wombat term')
    expect(details.findAll('.filter-label').map(label => label.text())).toEqual(['Models', 'Same as', 'Variants', 'Metadata'])
    const groups = details.findAll('.term-equivalents')
    expect(groups[0].findAll('a').map(link => link.text())).toEqual(['modelsdev:anthropic/claude-fable-5'])
    expect(groups[1].text()).toContain('snapshot')
  })

  it('offers the graph of the anchor a term belongs to, the term ringed, and marks a wombat term', async () => {
    vi.mocked(fetchTermEntry).mockResolvedValue({ ...fable, term: 'wombat:claude-fable-5', vocabulary: 'wombat', head: null, metadata: {} })
    vi.mocked(fetchAnchorGraph).mockResolvedValue({
      root: 'wombat:claude-fable-5',
      nodes: [
        { term: 'wombat:claude-fable-5', vocabulary: 'wombat', key: 'claude-fable-5', name: 'Claude Fable 5', anchor: true },
        { term: 'ecologits:claude-fable-5', vocabulary: 'ecologits', key: 'claude-fable-5', name: null, anchor: false },
      ],
      edges: [{ term: 'ecologits:claude-fable-5', head: 'wombat:claude-fable-5', kind: 'same', relation: null, placedBy: [{ rule: 'L4', why: '' }] }],
      flags: [],
    })
    await render('/encyclopaedia/model-id?term=wombat:claude-fable-5')

    expect(fetchAnchorGraph).toHaveBeenCalledWith('model-id', 'wombat:claude-fable-5')
    expect(wrapper.find('.term-details-head .wombat-verified').exists()).toBe(true)
    await wrapper.find('.anchor-graph-preview').trigger('click')
    /* the modal renders in the body */
    const nodes = [...document.body.querySelectorAll('.graph-node')]
    expect(nodes.map(node => node.querySelector('text')?.textContent)).toEqual(['ecologits:claude-fable-5', 'wombat:claude-fable-5'])
    nodes[0].dispatchEvent(new FocusEvent('focus'))
    await flushPromises()
    expect(document.body.querySelector('.floating-tip')?.textContent).toContain('Same as wombat:claude-fable-5')
    expect(document.body.querySelector('.floating-tip .rule-reason code')?.textContent).toBe('L4')
    nodes[0].dispatchEvent(new FocusEvent('blur'))
    await flushPromises()
    expect(document.body.querySelector('.floating-tip')).toBeNull()

    /* a linked term shows its anchor's graph too, itself ringed; a term no wombat term holds, none */
    vi.mocked(fetchTermEntry).mockResolvedValue(fable)
    await router.push('/encyclopaedia/model-id?term=ecologits:claude-fable-5')
    await flushPromises()
    expect(fetchAnchorGraph).toHaveBeenLastCalledWith('model-id', 'ecologits:claude-fable-5')
    expect(wrapper.find('.term-details-head .wombat-verified').exists()).toBe(false)
    expect(wrapper.findAll('.anchor-graph-preview .graph-current')).toHaveLength(1)

    vi.mocked(fetchAnchorGraph).mockRejectedValue(new Error('This term does not match a wombat term.'))
    await router.push('/encyclopaedia/model-id?term=ecologits:gpt-0')
    await flushPromises()
    expect(wrapper.find('.anchor-graph-preview').exists()).toBe(false)
  })

  it('sorts the list by a key the select offers, either way', async () => {
    await render('/encyclopaedia/model-id')

    await wrapper.find('#termSort').setValue('name')
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({ sort: 'name' })
    expect(browseTerms).toHaveBeenLastCalledWith({ format: 'model-id', vocabulary: '', query: '', sort: 'name', descending: false, offset: 0, limit: 50 })

    await wrapper.find('button[aria-label="Ascending, sort descending"]').trigger('click')
    await flushPromises()
    expect(browseTerms).toHaveBeenLastCalledWith({ format: 'model-id', vocabulary: '', query: '', sort: 'name', descending: true, offset: 0, limit: 50 })
  })

  it('links each term of a list, as a merge names its base models', async () => {
    vi.mocked(fetchTermEntry).mockResolvedValue({
      ...fable,
      metadata: {
        'base-model': { type: 'items', items: [
          { type: 'term', term: 'hf:Qwen/Qwen3-14B', format: 'model-id' },
          { type: 'term', term: 'hf:Qwen/Qwen3-14B-Base', format: 'model-id' },
        ] },
      },
    })
    await render('/encyclopaedia/model-id?term=ecologits:claude-fable-5')

    expect(wrapper.findAll('.term-details-item a').map(link => link.attributes('href'))).toEqual([
      '/encyclopaedia/model-id?term=hf:Qwen/Qwen3-14B&q=Qwen/Qwen3-14B&vocabulary=hf',
      '/encyclopaedia/model-id?term=hf:Qwen/Qwen3-14B-Base&q=Qwen/Qwen3-14B-Base&vocabulary=hf',
    ])
  })

  it('narrows the list to a linked term, its search box following, instead of resetting it', async () => {
    await render('/encyclopaedia/model-id?q=claude&offset=50&term=ecologits:claude-fable-5')

    await wrapper.find('.term-details-value a').trigger('click')
    await flushPromises()

    expect(router.currentRoute.value.query).toEqual({ term: 'ecologits:claude-fable-4', q: 'claude-fable-4', vocabulary: 'ecologits' })
    expect(browseTerms).toHaveBeenLastCalledWith({ format: 'model-id', vocabulary: 'ecologits', query: 'claude-fable-4', sort: 'key', descending: false, offset: 0, limit: 50 })
    expect((wrapper.find('#termSearch').element as HTMLInputElement).value).toBe('claude-fable-4')
  })

  it('shows the metadata keys the glossary defines for its type first, with their description', async () => {
    vi.mocked(fetchGlossary).mockResolvedValue(glossary)
    await render('/encyclopaedia/model-id?term=ecologits:claude-fable-5')

    const keys = wrapper.findAll('.term-details dt code')
    expect(keys.map(key => key.text())).toEqual(['base-model', 'architecture', 'warnings'])
    expect(wrapper.findAll('.term-details dt .glossary-key').map(key => key.text())).toEqual(['base-model', 'architecture'])
    expect(wrapper.findAll('.term-details dt .glossary-star')).toHaveLength(2)
    expect(wrapper.findAll('.term-details dt .pill-hint')).toHaveLength(2)

    await wrapper.find('.term-details dt .pill-hint').trigger('mouseenter')
    expect(document.body.querySelector('.pill-hint-bubble')?.textContent).toBe('The model this entry is a form of')
  })

  it('selects a term from its row, and closes its details', async () => {
    await render('/encyclopaedia/model-id')

    await wrapper.findAll('.record-row')[1].trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({ term: sonnet.term })

    await wrapper.find('.term-details .btn-reset').trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({})
  })

  it('says when an entry has no metadata', async () => {
    vi.mocked(fetchTermEntry).mockResolvedValue({ ...fable, metadata: {} })
    await render('/encyclopaedia/model-id?term=ecologits:claude-fable-5')

    expect(wrapper.find('.term-details').text()).toContain('No details from this vocabulary.')
  })
})
