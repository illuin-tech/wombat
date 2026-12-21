import { describe, expect, it } from 'vitest'
import { mount, RouterLinkStub } from '@vue/test-utils'
import type { WorkerStatus } from '@/domain/worker'
import HealthBand from './HealthBand.vue'
import PushBars from './PushBars.vue'
import WorkerTable from './WorkerTable.vue'

const healthy: WorkerStatus = {
  id: 'east',
  health: 'HEALTHY',
  lastContactAt: '2026-01-01T00:00:00Z',
  info: {
    at: '2026-01-01T00:00:00Z',
    version: '1.2.3',
    instance: 'east-pod-0',
    startedAt: '2025-12-31T00:00:00Z',
    heartbeat: '10s',
    environmentsFile: 'monitored/monitored-environments.yaml',
    environmentsApi: true,
    modules: [
      { type: 'tech.illuin.wombat-module.kubernetes-api', active: true, activeHere: true },
      { type: 'tech.illuin.wombat-module.llm-static', active: false, activeHere: true },
    ],
    sampling: [
      { environment: 'prod', asset: 'cluster', type: 'tech.illuin.wombat-module.kubernetes-api', every: 10, lastAt: '2026-01-01T00:00:00Z', lastMetrics: 42, stalled: false },
    ],
  },
  declaration: {
    at: '2026-01-01T00:00:00Z',
    environments: [{ id: 'prod', workspace: null }, { id: 'lab', workspace: 'research' }],
    assets: 3,
    families: { KUBERNETES_CONTAINER: 2, LLM: 1 },
  },
  declarationError: null,
  push: { at: '2026-01-01T00:00:00Z', saved: 12, skipped: 0, errors: [] },
  pushes: [{ at: '2026-01-01T00:00:00Z', saved: 12, skipped: 0 }],
  healthHistory: [{ since: '2025-12-31T00:00:00Z', health: 'HEALTHY' }],
}

const failing: WorkerStatus = {
  id: 'west',
  health: 'FAILING',
  lastContactAt: '2026-01-01T00:00:00Z',
  info: {
    ...healthy.info!,
    version: '1.1.0',
    modules: [{ type: 'tech.illuin.wombat-module.llm-metrics', active: true, activeHere: false }],
    sampling: [
      { environment: 'aws', asset: 'eks', type: 'tech.illuin.wombat-module.kubernetes-api', every: 60, lastAt: null, lastMetrics: null, stalled: true },
    ],
  },
  declaration: null,
  declarationError: { at: '2026-01-01T00:00:00Z', message: 'Asset a of type t is not monitorable' },
  push: {
    at: '2026-01-01T00:00:00Z',
    saved: 1,
    skipped: 3,
    errors: [{ assetId: 'llm', assetType: 'tech.illuin.wombat-module.llm-metrics', reason: 'No active module for asset type tech.illuin.wombat-module.llm-metrics', count: 3 }],
  },
  pushes: [{ at: '2026-01-01T00:00:00Z', saved: 1, skipped: 3 }],
  healthHistory: [{ since: '2026-01-01T00:00:00Z', health: 'FAILING' }],
}

const unreported: WorkerStatus = { ...healthy, id: 'old', info: null }
const older: WorkerStatus = { ...healthy, id: 'older', info: { ...healthy.info!, sampling: null } }
const idle: WorkerStatus = { ...healthy, id: 'idle', info: { ...healthy.info!, sampling: [] } }

function mountTable(workers: WorkerStatus[], loading = false) {
  return mount(WorkerTable, { props: { workers, loading, aggregatorVersion: '1.2.3' }, global: { stubs: { RouterLink: RouterLinkStub } } })
}

describe('WorkerTable', () => {
  it('renders placeholder rows while the workers load', () => {
    const wrapper = mountTable([], true)

    expect(wrapper.findAll('tbody tr')).toHaveLength(3)
    expect(wrapper.find('.table-empty').exists()).toBe(false)
    wrapper.unmount()
  })

  it('tells when no worker called the aggregator yet', () => {
    const wrapper = mountTable([])

    expect(wrapper.get('.table-empty').text()).toContain('No worker called this aggregator')
    wrapper.unmount()
  })

  it('shows the instance, version, status, declaration and push of each worker', () => {
    const wrapper = mountTable([healthy])
    const cells = wrapper.findAll('tbody tr.worker-row td')

    expect(cells[0].text()).toContain('east')
    expect(cells[0].text()).toContain('east-pod-0')
    expect(cells[1].text()).toBe('1.2.3')
    expect(cells[0].get('.worker-status').classes()).toContain('good')
    expect(cells[0].get('.worker-status').text()).toBe('Healthy')
    expect(cells[2].findComponent(HealthBand).props('large')).toBeFalsy()
    expect(cells[4].text()).toContain('2 environments')
    expect(cells[4].findAll('.asset-type-tag').map(tag => tag.text())).toEqual(['2', '1'])
    expect(cells[5].get('.push-series').text()).toBe('12 series saved')
    expect(cells[5].text()).not.toContain('skipped')
    expect(cells[6].findComponent(PushBars).exists()).toBe(true)
    expect(cells[7].text()).toBe('—')
    wrapper.unmount()
  })

  it('flags another version, the rejected declaration, the modules the aggregator lacks and the skipped metrics', () => {
    const wrapper = mountTable([failing])
    const cells = wrapper.findAll('tbody tr.worker-row td')

    expect(cells[1].text()).toContain('1.1.0')
    expect(cells[1].text()).toContain('Differs')
    expect(cells[0].get('.worker-status').classes()).toContain('bad')
    expect(cells[4].text()).toContain('None accepted yet')
    expect(cells[5].text()).toContain('4 series: 1 saved, 3 skipped')
    expect(cells[7].text()).toContain('Declaration rejected')
    expect(cells[7].text()).toContain('is not monitorable')
    expect(cells[7].text()).toContain('1 module not active on the aggregator')
    expect(cells[7].text()).toContain('llm: No active module for asset type tech.illuin.wombat-module.llm-metrics (3 metrics)')
    expect(cells[7].get('.stalled-issue').text()).toBe('1 asset not sampled lately: eks')
    wrapper.unmount()
  })

  it('folds the environments, sampled assets and modules, opening those with something to fix', async () => {
    const wrapper = mountTable([healthy, failing])
    const toggles = wrapper.findAll('.worker-toggle')
    await toggles[0].trigger('click')
    await toggles[1].trigger('click')
    const [east, west] = wrapper.findAll('.worker-details')

    expect(east.get('.environments-list summary').text()).toBe('2 environments')
    expect(east.get('.environments-list').attributes('open')).toBeUndefined()
    expect(east.get('.modules-list summary').text()).toBe('2 modules, 1 active')
    expect(east.get('.modules-list').attributes('open')).toBeUndefined()
    expect(east.get('.sampling-list summary').text()).toBe('1 asset')
    expect(east.get('.sampling-list').attributes('open')).toBeUndefined()
    expect(east.get('.sampling-list li').text()).toMatch(/cluster\s*in prod, every 10s:\s*sampled .*, 42 metrics/)

    expect(west.find('.environments-list').exists()).toBe(false)
    expect(west.get('.modules-list summary').text()).toBe('1 module, 1 active, 1 not on the aggregator')
    expect(west.get('.modules-list').attributes('open')).toBeDefined()
    expect(west.get('.sampling-list summary').text()).toBe('1 asset, 1 not sampled lately')
    expect(west.get('.sampling-list').attributes('open')).toBeDefined()
    expect(west.get('.sampling-list li').text()).toContain('not sampled since the worker started')
    wrapper.unmount()
  })

  it('shows the configuration, environments and modules of a worker once expanded', async () => {
    const wrapper = mountTable([healthy])
    expect(wrapper.find('.worker-details').exists()).toBe(false)

    await wrapper.get('.worker-toggle').trigger('click')
    const details = wrapper.get('.worker-details')

    expect(details.getComponent(HealthBand).props('large')).toBe(true)
    expect(details.getComponent(PushBars).props('large')).toBe(true)

    expect(details.text()).toContain('10s')
    expect(details.text()).toContain('monitored/monitored-environments.yaml, and its API')
    const links = details.findAllComponents(RouterLinkStub)
    expect(links.map((link: { text(): string }) => link.text())).toEqual(['prod', 'lab'])
    expect(links[0].props('to')).toEqual({ name: 'environment', params: { id: 'prod' } })
    expect(links[1].props('to')).toEqual({ name: 'w-environment', params: { id: 'lab', workspace: 'research' } })
    expect(details.text()).toContain('kubernetes-api')
    expect(details.text()).toMatch(/llm-static\s*\(disabled\)/)

    await wrapper.get('.worker-toggle').trigger('click')
    expect(wrapper.find('.worker-details').exists()).toBe(false)
    wrapper.unmount()
  })

  it('tells a worker which did not report its info yet', async () => {
    const wrapper = mountTable([unreported])

    expect(wrapper.findAll('tbody tr.worker-row td')[1].text()).toBe('Unknown')
    await wrapper.get('.worker-toggle').trigger('click')
    expect(wrapper.get('.worker-details').text()).toContain('did not tell its configuration yet')
    expect(wrapper.find('.sampling-unknown').exists()).toBe(true)
    wrapper.unmount()
  })

  it('tells a worker which samples no asset from one which does not tell what it samples', async () => {
    const wrapper = mountTable([older, idle])
    for (const toggle of wrapper.findAll('.worker-toggle')) await toggle.trigger('click')
    const [olderDetails, idleDetails] = wrapper.findAll('.worker-details')

    expect(olderDetails.get('.sampling-unknown').text()).toContain('older than the aggregator')
    expect(idleDetails.text()).toContain('It samples no asset.')
    expect(idleDetails.find('.sampling-unknown').exists()).toBe(false)
    wrapper.unmount()
  })
})
