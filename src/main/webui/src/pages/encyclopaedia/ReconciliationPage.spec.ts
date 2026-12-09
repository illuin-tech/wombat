import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import type { Reconciliation } from '@/domain/termReconciliation'
import {
  fetchCoverage,
  fetchCoveredTerms,
  fetchFlagCategories,
  fetchFlags,
  fetchReconciliation,
  fetchReconciliationHistory,
  fetchRuleTerms,
} from '@/services/api/termReconciliation'
import ReconciliationPage from './ReconciliationPage.vue'

vi.mock('@/services/api/termReconciliation', () => ({
  fetchReconciliation: vi.fn(),
  fetchCoverage: vi.fn(),
  fetchCoveredTerms: vi.fn(),
  fetchFlagCategories: vi.fn(),
  fetchFlags: vi.fn(),
  fetchRuleTerms: vi.fn(),
  fetchReconciliationHistory: vi.fn(),
}))

const kpis = { format: 'model-id', terms: 3, anchors: 1, variantAnchors: 0, unlinked: 1, warnings: 1, listed: 3, matched: 2, coverage: [] }
const run = { startedAt: '2026-12-06T06:00:00Z', finishedAt: '2026-12-06T06:00:01Z', durationMs: 175, error: null, added: 2, moved: 0, kept: 0, retired: 0, kpis: [kpis] }
/* One anchor of two vocabularies, a term listed by one only */
const reconciliation: Reconciliation = {
  run,
  pipelines: [{
    format: 'model-id',
    stages: [
      { stage: 'SORT', label: 'Sort', description: 'Set aside.', rules: [{ id: 'S1', name: 'Routers and moving entries', description: 'Never linked.', settings: {}, applied: 0 }] },
      { stage: 'GUARD', label: 'Guard', description: 'Keep apart.', rules: [{ id: 'V2', name: 'Tuned and base apart', description: 'Two models.', settings: { words: ['it', 'instruct'] }, applied: 0 }] },
      { stage: 'LINK', label: 'Link', description: 'Match.', rules: [{ id: 'L4', name: 'Undated terms are the model', description: 'Same as the model.', settings: {}, applied: 2 }] },
    ],
  }],
}

let wrapper: VueWrapper

async function render(): Promise<void> {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/encyclopaedia', name: 'encyclopaedia', component: { template: '<div />' } },
      { path: '/encyclopaedia/reconciliation', name: 'encyclopaedia-reconciliation', component: ReconciliationPage },
      { path: '/encyclopaedia/:format', name: 'encyclopaedia-type', component: { template: '<div />' } },
    ],
  })
  await router.push('/encyclopaedia/reconciliation')
  wrapper = mount({ template: '<RouterView />' }, { global: { plugins: [router] }, attachTo: document.body })
  await flushPromises()
}

beforeEach(() => {
  vi.mocked(fetchReconciliation).mockResolvedValue(reconciliation)
  vi.mocked(fetchFlagCategories).mockResolvedValue([{ category: 'Names disagree', severity: 'WARN', count: 25 }, { category: 'Too few vocabularies', severity: 'INFO', count: 1 }])
  vi.mocked(fetchFlags).mockImplementation(async (_format, category) => category === 'Names disagree'
    ? { total: 25, flags: [{ rule: 'C3', category, severity: 'WARN', note: 'few words shared', terms: [], anchors: ['qwen3-32b'] }] }
    : { total: 1, flags: [{ rule: 'A1', category, severity: 'INFO', note: 'listed by hf only', terms: ['hf:Qwen/Qwen3-8B'], anchors: [] }] })
  vi.mocked(fetchCoverage).mockResolvedValue([{ vocabulary: 'hf', terms: 2, same: 1, snapshot: 0, variant: 0, unlinked: 1 }])
  vi.mocked(fetchReconciliationHistory).mockResolvedValue({ total: 1, runs: [run] })
  vi.mocked(fetchRuleTerms).mockResolvedValue({ rule: reconciliation.pipelines[0].stages[2].rules[0], total: 2, targets: [{ target: 'hf:Qwen/Qwen3-32B', why: '' }, { target: 'modelsdev:alibaba/qwen3-32b', why: '' }] })
  vi.mocked(fetchCoveredTerms).mockResolvedValue({ total: 1, terms: [{ term: 'hf:Qwen/Qwen3-8B', name: null, head: null, relation: null, placedBy: [] }] })
})

afterEach(() => {
  wrapper.unmount()
  document.body.innerHTML = ''
  vi.clearAllMocks()
})

describe('ReconciliationPage', () => {
  it('pages the flags of a category, 15 at a time', async () => {
    await render()

    expect(fetchFlagCategories).toHaveBeenCalledWith('model-id')
    await wrapper.findAll('.reconciliation-reason').find(chip => chip.text().includes('Names disagree'))!.trigger('click')
    await flushPromises()
    expect(fetchFlags).toHaveBeenCalledWith('model-id', 'Names disagree', 0, 15)
    const next = wrapper.findAll('.encyclopaedia-pager button').find(button => button.text() === 'Next')!
    await next.trigger('click')
    await flushPromises()
    expect(fetchFlags).toHaveBeenLastCalledWith('model-id', 'Names disagree', 15, 15)
  })

  it('shows the latest run\'s figures and its rules by stage, left to right, each explained in a tooltip', async () => {
    await render()

    expect(wrapper.find('.reconciliation-figures').text()).toContain('took 175 ms')
    expect(wrapper.findAll('.pipeline-stage-head').map(head => head.text())).toEqual(['Sort', 'Guard', 'Link'])
    expect(wrapper.findAll('.pipeline-arrow')).toHaveLength(2)

    await wrapper.findAll('.pipeline-rule')[1].trigger('mouseenter')
    expect(wrapper.find('.floating-tip').text()).toContain('Settings: words instruct, it')
    await wrapper.findAll('.pipeline-rule')[1].trigger('mouseleave')
    expect(wrapper.find('.floating-tip').exists()).toBe(false)
  })

  it('opens what a rule applied to, a page at a time, each a link to the term', async () => {
    await render()

    await wrapper.findAll('.pipeline-rule')[2].trigger('click')
    await flushPromises()

    expect(fetchRuleTerms).toHaveBeenCalledWith('model-id', 'L4', 0, 15)
    expect(wrapper.findAll('.reconciliation-targets a').map(link => link.text())).toEqual(['hf:Qwen/Qwen3-32B', 'modelsdev:alibaba/qwen3-32b'])
    expect(wrapper.find('.reconciliation-list .encyclopaedia-pager').text()).toContain('1–2 of 2')
  })

  it('draws each vocabulary\'s coverage, and lists the terms behind a figure', async () => {
    await render()

    expect(wrapper.findAll('.coverage-segment').map(segment => segment.attributes('style'))).toEqual(['width: 50%;', 'width: 50%;'])
    await wrapper.find('td .btn-link-inline').trigger('click')
    await flushPromises()

    expect(fetchCoveredTerms).toHaveBeenCalledWith('model-id', 'hf', 'same', 0, 15)
    expect(wrapper.find('.reconciliation-list .encyclopaedia-pager').text()).toContain('1–1 of 1')
    expect(wrapper.find('td .coverage-text-same').exists()).toBe(true)
    expect(wrapper.find('.reconciliation-list').text()).toContain('hf:Qwen/Qwen3-8B')
  })

  it('lists the terms a rule left unlinked among the flags, with the rule that did', async () => {
    await render()

    await wrapper.findAll('.reconciliation-reason').find(chip => chip.text().includes('Too few vocabularies'))!.trigger('click')
    await flushPromises()

    expect(fetchFlags).toHaveBeenCalledWith('model-id', 'Too few vocabularies', 0, 15)
    expect(wrapper.find('.reconciliation-list').text()).toContain('A1')
    expect(wrapper.find('.reconciliation-list').text()).toContain('hf:Qwen/Qwen3-8B')
    expect(wrapper.find('.reconciliation-list .encyclopaedia-pager').text()).toContain('1–1 of 1')
  })

  it('says so before any run', async () => {
    vi.mocked(fetchReconciliation).mockRejectedValue(new Error('No reconciliation has run yet.'))
    await render()

    expect(wrapper.text()).toContain('No reconciliation has run yet.')
  })
})
