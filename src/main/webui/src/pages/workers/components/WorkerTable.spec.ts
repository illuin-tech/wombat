import { describe, expect, it } from 'vitest'
import { mount, RouterLinkStub, type VueWrapper } from '@vue/test-utils'
import type { WorkerHealth, WorkerStatus } from '@/domain/worker'
import { failing, healthy } from '@/pages/workers/model/workers.fixture'
import HealthBand from './HealthBand.vue'
import PushBars from './PushBars.vue'
import WorkerTable from './WorkerTable.vue'

function mountTable(workers: WorkerStatus[], props: { loading?: boolean; only?: WorkerHealth[] } = {}) {
  return mount(WorkerTable, { props: { workers, aggregatorVersion: '1.2.3', ...props }, global: { stubs: { RouterLink: RouterLinkStub, teleport: true } } })
}

function shown(wrapper: VueWrapper): string[] {
  return wrapper.findAll('.worker-row .worker-chip').map(chip => chip.text().replace(/^Worker\s*/, ''))
}

describe('WorkerTable', () => {
  it('renders placeholder rows while the workers load', () => {
    const wrapper = mountTable([], { loading: true })

    expect(wrapper.findAll('.worker-row')).toHaveLength(3)
    expect(wrapper.find('.table-empty').exists()).toBe(false)
    wrapper.unmount()
  })

  it('tells when no worker called the aggregator yet', () => {
    const wrapper = mountTable([])

    expect(wrapper.get('.table-empty').text()).toContain('No worker called this aggregator')
    wrapper.unmount()
  })

  it('shows the instance, version, status, declaration, push and history of each worker', () => {
    const wrapper = mountTable([healthy])
    const row = wrapper.get('.worker-row')

    expect(row.get('.worker-runs').text()).toBe('1.2.3east-pod-0')
    expect(row.get('.worker-states').text()).toBe('Healthy')
    expect(row.get('.worker-states .status-chip').classes()).toContain('good')
    expect(row.get('.worker-activity').text()).toContain('2 environments')
    expect(row.findAll('.asset-type-tag').map(tag => tag.text())).toEqual(['2', '1'])
    expect(row.get('.worker-activity').text()).toContain('12 series saved')
    expect(row.get('.worker-activity').text()).not.toContain('lost')
    expect(row.getComponent(HealthBand).props('large')).toBeFalsy()
    expect(row.findComponent(PushBars).exists()).toBe(true)
    wrapper.unmount()
  })

  it('counts the errors and warnings of a worker in its row, and leaves their messages to its details', () => {
    const wrapper = mountTable([failing])
    const row = wrapper.get('.worker-row')

    expect(row.get('.worker-states .status-chip').classes()).toContain('critical')
    expect(row.findAll('.worker-issue-count').map(count => count.text())).toEqual(['2 errors', '2 warnings'])
    expect(row.get('.worker-runs').text()).toContain('Differs')
    expect(row.get('.worker-activity').text()).toContain('None accepted yet')
    expect(row.get('.worker-activity').text()).toContain('3 lost')
    expect(row.text()).not.toContain('is not monitorable')
    wrapper.unmount()
  })

  it('warns of a worker whose metrics are all lost, without failing it', () => {
    const wrapper = mountTable([{ ...healthy, pushes: failing.pushes, pushedAssets: failing.pushedAssets.slice(1) }])

    expect(wrapper.get('.worker-states').text()).toBe('Healthy1 warning')
    wrapper.unmount()
  })

  it('tells when a worker last pushed, even before the last 6 hours', () => {
    const wrapper = mountTable([{ ...healthy, pushes: [], pushedAssets: [] }, { ...healthy, id: 'new', lastPushAt: null, pushes: [], pushedAssets: [] }])
    const [quiet, never] = wrapper.findAll('.worker-activity')

    expect(quiet.text()).not.toContain('None yet')
    expect(never.text()).toContain('None yet')
    wrapper.unmount()
  })

  it('tells a worker which did not report its info yet', () => {
    const wrapper = mountTable([{ ...healthy, info: null }])

    expect(wrapper.get('.worker-runs').text()).toBe('Unknown version')
    wrapper.unmount()
  })

  it('keeps the workers of the statuses asked for, or all when none is', async () => {
    const wrapper = mountTable([healthy, failing], { only: ['FAILING'] })
    expect(shown(wrapper)).toEqual(['west'])

    await wrapper.setProps({ only: [] })
    expect(shown(wrapper)).toEqual(['east', 'west'])
    wrapper.unmount()
  })

  it('opens the details from the button or the issue count, and keeps them open when the worker leaves the filter', async () => {
    const wrapper = mountTable([healthy, failing], { only: ['FAILING'] })
    expect(wrapper.find('.worker-details').exists()).toBe(false)

    await wrapper.get('.worker-issue-count').trigger('click')
    expect(wrapper.get('.asset-modal-title').text()).toBe('west')

    await wrapper.setProps({ workers: [healthy, { ...failing, health: 'HEALTHY' }] })
    expect(shown(wrapper)).toEqual([])
    expect(wrapper.get('.asset-modal-title').text()).toBe('west')

    await wrapper.get('.asset-modal-close').trigger('click')
    expect(wrapper.find('.worker-details').exists()).toBe(false)
    await wrapper.setProps({ only: [] })
    await wrapper.get('.worker-open').trigger('click')
    expect(wrapper.get('.asset-modal-title').text()).toBe('east')
    wrapper.unmount()
  })
})
