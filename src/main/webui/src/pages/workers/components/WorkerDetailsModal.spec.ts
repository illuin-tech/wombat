import { describe, expect, it } from 'vitest'
import { mount, RouterLinkStub, type DOMWrapper } from '@vue/test-utils'
import type { AssetSampling, WorkerStatus } from '@/domain/worker'
import { failing, healthy } from '@/pages/workers/model/workers.fixture'
import HealthBand from './HealthBand.vue'
import PushBars from './PushBars.vue'
import WorkerDetailsModal from './WorkerDetailsModal.vue'

const NOW = new Date('2026-01-01T00:00:00Z')

function mountDetails(worker: WorkerStatus | null) {
  return mount(WorkerDetailsModal, { props: { worker, now: NOW }, global: { stubs: { RouterLink: RouterLinkStub, teleport: true } } })
}

function sampled(asset: string, stalled = false): AssetSampling {
  return { ...healthy.info!.sampling![0], asset, stalled }
}

function firstCells(table: DOMWrapper<Element>): string[] {
  return table.findAll('tbody tr').map(row => row.get('td').text())
}

describe('WorkerDetailsModal', () => {
  it('stays closed without a worker', () => {
    const wrapper = mountDetails(null)

    expect(wrapper.find('.worker-details').exists()).toBe(false)
    wrapper.unmount()
  })

  it('tells the issues first, in full', () => {
    const wrapper = mountDetails(failing)
    const issues = wrapper.get('.worker-details > :first-child')

    expect(issues.classes()).toContain('worker-issues')
    expect(issues.findAll('dt').map(kind => kind.text())).toEqual(['Declaration', 'Sampling', 'Modules', 'Metrics'])
    expect(issues.get('h4').text()).toBe('2 errors, 2 warnings')
    expect(issues.findAll('dt').map(kind => kind.classes()[0])).toEqual(['error', 'error', 'warning', 'warning'])
    expect(issues.text()).toContain('Asset a of type t is not monitorable')
    expect(issues.text()).toMatch(/llm, .*: No active module for asset type tech.illuin.wombat-module.llm-metrics/)
    wrapper.unmount()
  })

  it('shows the history, the configuration and the modules', () => {
    const wrapper = mountDetails(healthy)
    const facts = wrapper.get('.worker-facts')

    expect(wrapper.find('.worker-issues').exists()).toBe(false)
    expect(wrapper.getComponent(HealthBand).props('large')).toBe(true)
    expect(wrapper.getComponent(PushBars).props('large')).toBe(true)
    expect(facts.findAll('dd .tech-name').map(name => name.text())).toEqual(['east-pod-0', '1.2.3', 'monitored/monitored-environments.yaml'])
    expect(facts.text()).toContain('and its API')
    expect(facts.text()).toContain('Modules: 1 active of 2')
    expect(facts.findAll('.worker-modules li').map(module => module.text())).toEqual(['kubernetes-api', 'llm-staticDisabled'])
    wrapper.unmount()
  })

  it('flags a module which the aggregator lacks', () => {
    const wrapper = mountDetails(failing)

    expect(wrapper.get('.worker-modules .module-state').text()).toBe('Not active on the aggregator')
    wrapper.unmount()
  })

  it('links the modules, the environments in their workspace, and the assets by their id on the aggregator', () => {
    const wrapper = mountDetails(healthy)
    const links = wrapper.findAllComponents(RouterLinkStub).map((link: { text(): string; props(name: string): unknown }) => [link.text(), link.props('to')])

    expect(links).toEqual([
      ['kubernetes-api', { name: 'module', params: { type: 'tech.illuin.wombat-module.kubernetes-api' } }],
      ['llm-static', { name: 'module', params: { type: 'tech.illuin.wombat-module.llm-static' } }],
      ['prod', { name: 'environment', params: { id: 'prod' } }],
      ['lab', { name: 'w-environment', params: { id: 'lab', workspace: 'research' } }],
      ['cluster', { name: 'environment', params: { id: 'prod' }, query: { asset: 'east.cluster' } }],
      ['kubernetes-api', { name: 'module', params: { type: 'tech.illuin.wombat-module.kubernetes-api' } }],
    ])
    wrapper.unmount()
  })

  it('does not link an asset whose environment is not declared', () => {
    const wrapper = mountDetails(failing)
    const assets = wrapper.findAll('table').at(-1)!

    expect(firstCells(assets)).toEqual(['eks', 'llm'])
    expect(assets.get('td').findComponent(RouterLinkStub).exists()).toBe(false)
    expect(assets.text()).toContain('Not since it started')
    expect(assets.text()).toContain('Stalled')
    wrapper.unmount()
  })

  it('pages the assets, those not sampled lately first, and starts over with another worker', async () => {
    const names = Array.from({ length: 12 }, (_, index) => `asset-${index}`)
    const sampling = names.map((name, index) => sampled(name, index === 11))
    const many: WorkerStatus = { ...healthy, id: 'many', pushedAssets: [], info: { ...healthy.info!, sampling } }
    const wrapper = mountDetails(many)
    const assets = () => firstCells(wrapper.findAll('table').at(-1)!)
    expect(assets()).toEqual(['asset-11', ...names.slice(0, 9)])

    await wrapper.findAll('.list-pager button')[1].trigger('click')
    expect(assets()).toEqual(['asset-9', 'asset-10'])

    await wrapper.setProps({ worker: { ...many, id: 'other' } })
    expect(assets()).toHaveLength(10)
    wrapper.unmount()
  })

  it('goes back to the last page when a refresh shortens the assets', async () => {
    const many = (count: number): WorkerStatus => ({ ...healthy, pushedAssets: [], info: { ...healthy.info!, sampling: Array.from({ length: count }, (_, index) => sampled(`asset-${index}`)) } })
    const wrapper = mountDetails(many(12))
    await wrapper.findAll('.list-pager button')[1].trigger('click')

    await wrapper.setProps({ worker: many(3) })
    expect(firstCells(wrapper.findAll('table').at(-1)!)).toEqual(['asset-0', 'asset-1', 'asset-2'])
    wrapper.unmount()
  })

  it('tells what was saved and lost for each asset, even one it does not tell it samples', () => {
    const wrapper = mountDetails({ ...failing, info: { ...failing.info!, sampling: null } })
    const rows = wrapper.findAll('table').at(-1)!.findAll('tbody tr').map(row => row.findAll('td').map(cell => cell.text()))

    expect(rows.map(([asset, , , sampled, saved, lost]) => [asset, sampled, saved, lost])).toEqual([
      ['llm', 'Unknown', '0', '3'],
      ['eks', 'Unknown', '1', '0'],
    ])
    wrapper.unmount()
  })

  it('tells a worker which samples no asset from one which does not tell what it samples', () => {
    const idle = mountDetails({ ...healthy, pushedAssets: [], info: { ...healthy.info!, sampling: [] } })
    const older = mountDetails({ ...healthy, pushedAssets: [], info: { ...healthy.info!, sampling: null } })
    const unreported = mountDetails({ ...healthy, info: null })

    expect(idle.get('.table-empty').text()).toBe('It samples no asset.')
    expect(older.get('.table-empty').text()).toContain('older than the aggregator')
    expect(unreported.text()).toContain('did not tell its configuration yet')
    for (const wrapper of [idle, older, unreported]) wrapper.unmount()
  })
})
