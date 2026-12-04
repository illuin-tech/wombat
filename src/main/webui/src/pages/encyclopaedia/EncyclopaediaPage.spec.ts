import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import type { VocabularyState } from '@/domain/term'
import { browseTerms, fetchVocabularies } from '@/services/api/terms'
import EncyclopaediaPage from './EncyclopaediaPage.vue'

const session = vi.hoisted(() => ({ setPermissions: (_permissions: string[]): void => {} }))

vi.mock('@/services/auth/session', async () => {
  const { readonly, ref } = await import('vue')
  const appInfo = ref<unknown>(null)
  session.setPermissions = permissions => {
    appInfo.value = { auth: { enabled: true }, user: { authenticated: true, name: 'someone', roles: [], permissions }, ui: { maxDateRange: { millis: 0, label: '' } } }
  }
  return { useAppInfo: () => ({ appInfo: readonly(appInfo) }), loadAppInfo: vi.fn() }
})
vi.mock('@/services/api/terms', () => ({ browseTerms: vi.fn(), fetchVocabularies: vi.fn() }))

/* As the catalog serves them, those listing the most terms first */
const vocabularies: VocabularyState[] = [
  { vocabulary: 'boavizta', module: 'tech.illuin.wombat-module.boavizta', total: 2336, counts: { 'server-provider-id': 5, 'cloud-instance-id': 2331 }, refreshedAt: '2026-12-03T06:00:00Z', failedAt: null, error: null },
  { vocabulary: 'openrouter', module: 'tech.illuin.wombat-module.llm-openrouter', total: 428, counts: { 'model-id': 369, 'model-provider-id': 59 }, refreshedAt: '2026-12-03T06:00:00Z', failedAt: '2026-12-03T07:00:00Z', error: 'Read timed out' },
  { vocabulary: 'ecologits', module: 'tech.illuin.wombat-module.ecologits', total: 357, counts: { 'model-id': 351, 'model-provider-id': 6 }, refreshedAt: '2026-12-03T06:00:00Z', failedAt: null, error: null },
  { vocabulary: 'anthropic', module: 'tech.illuin.wombat-module.llm-anthropic', total: 0, counts: {}, refreshedAt: '2026-12-03T06:00:00Z', failedAt: null, error: null },
]

let wrapper: VueWrapper
let router: Router

async function render(path: string, permissions = ['ui.encyclopaedia.read', 'ui.modules.read']): Promise<void> {
  session.setPermissions(permissions)
  router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/encyclopaedia', name: 'encyclopaedia', component: EncyclopaediaPage },
      { path: '/encyclopaedia/:format', name: 'encyclopaedia-type', component: { template: '<div />' } },
      { path: '/modules/:type', name: 'module', component: { template: '<div />' } },
    ],
  })
  await router.push(path)
  wrapper = mount({ template: '<RouterView />' }, { global: { plugins: [router] }, attachTo: document.body })
  await flushPromises()
}

beforeEach(() => {
  vi.mocked(fetchVocabularies).mockResolvedValue(vocabularies)
})

afterEach(() => {
  wrapper.unmount()
  document.body.innerHTML = ''
  vi.clearAllMocks()
})

describe('EncyclopaediaPage', () => {
  it('shows a card per type with its count per vocabulary, the largest first', async () => {
    await render('/encyclopaedia')

    const cards = wrapper.findAll('.encyclopaedia-card')
    expect(cards.map(card => card.find('.encyclopaedia-card-label').text())).toEqual(['Models', 'Model providers', 'Cloud providers', 'Cloud instance types'])
    expect(cards[0].find('.encyclopaedia-card-total').text()).toBe('720')
    expect(cards[0].findAll('.encyclopaedia-card-line .vocabulary-tag').map(tag => tag.text())).toEqual(['openrouter', 'ecologits'])
    expect(cards[0].attributes('href')).toBe('/encyclopaedia/model-id')
  })

  it('lists the vocabularies as served, with a failed refresh and a vocabulary listing nothing', async () => {
    await render('/encyclopaedia')

    const rows = wrapper.findAll('.record-table tbody tr')
    expect(rows.map(row => row.find('.vocabulary-tag').text())).toEqual(['boavizta', 'openrouter', 'ecologits', 'anthropic'])
    expect(rows[1].text()).toContain('Last refresh failed')
    expect(rows[3].text()).toContain('None listed')
  })

  it('opens a vocabulary from the query, linking to its types filtered on it, and closes it back', async () => {
    await render('/encyclopaedia?vocabulary=openrouter')

    const dialog = document.querySelector('.vocabulary-dialog')
    expect(dialog?.textContent).toContain('tech.illuin.wombat-module.llm-openrouter')
    expect(dialog?.textContent).toContain('Read timed out')
    const links = [...document.querySelectorAll<HTMLAnchorElement>('.vocabulary-type-link')]
    expect(links.map(link => link.getAttribute('href'))).toEqual(['/encyclopaedia/model-id?vocabulary=openrouter', '/encyclopaedia/model-provider-id?vocabulary=openrouter'])

    document.querySelector<HTMLButtonElement>('.asset-modal-close')?.click()
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({})
  })

  it('opens a vocabulary from its row, by click or Enter', async () => {
    await render('/encyclopaedia')
    const rows = wrapper.findAll('.record-table tbody tr')

    await rows[2].trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({ vocabulary: 'ecologits' })

    await rows[0].trigger('keydown', { key: 'Enter' })
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({ vocabulary: 'boavizta' })
  })

  it('links the vocabulary to its module page, only for those who can see it', async () => {
    await render('/encyclopaedia?vocabulary=boavizta')
    expect(document.querySelector('.vocabulary-dialog a.asset-type-link')?.getAttribute('href')).toBe('/modules/tech.illuin.wombat-module.boavizta')
    wrapper.unmount()
    document.body.innerHTML = ''

    await render('/encyclopaedia?vocabulary=boavizta', ['ui.encyclopaedia.read'])
    expect(document.querySelector('.vocabulary-dialog')).not.toBeNull()
    expect(document.querySelector('.vocabulary-dialog a.asset-type-link')).toBeNull()
  })

  it('searches every type, linking each match to its list with it selected', async () => {
    vi.useFakeTimers()
    vi.mocked(browseTerms).mockResolvedValue({
      total: 1,
      entries: [{ format: 'model-id', term: 'ecologits:claude-fable-5', vocabulary: 'ecologits', key: 'claude-fable-5', name: null, metadata: {} }],
    })
    await render('/encyclopaedia')

    await wrapper.find('#encyclopaediaSearch').setValue('fable')
    vi.advanceTimersByTime(250)
    vi.useRealTimers()
    await flushPromises()

    expect(browseTerms).toHaveBeenCalledWith({ query: 'fable', limit: 25 })
    expect(wrapper.find('.encyclopaedia-card').exists()).toBe(false)
    await wrapper.find('.record-row').trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.fullPath).toBe('/encyclopaedia/model-id?q=claude-fable-5&term=ecologits:claude-fable-5')
  })
})
