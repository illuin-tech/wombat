import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import type { WorkerStatus } from '@/domain/worker'

const NOW = new Date('2026-01-01T12:00:00Z')

function worker(overrides: Partial<WorkerStatus>): WorkerStatus {
  return {
    id: 'east', health: 'HEALTHY', lastContactAt: NOW.toISOString(), info: null, declaration: null, declarationError: null, lastPushAt: null, pushedAssets: [],
    pushes: [], healthHistory: [], ...overrides,
  }
}

/* The chart laid out 600 px wide: an offset of 100 px per hour of the 6 */
function layOut(svg: Element): void {
  svg.getBoundingClientRect = () => ({ left: 0, top: 0, width: 600, height: 20, right: 600, bottom: 20, x: 0, y: 0, toJSON: () => ({}) })
}
import HealthBand from './HealthBand.vue'

const HISTORY: WorkerStatus['healthHistory'] = [
  { since: '2026-01-01T00:00:00Z', health: 'HEALTHY' },
  { since: '2026-01-01T09:00:00Z', health: 'SILENT' },
  { since: '2026-01-01T10:30:00Z', health: 'HEALTHY' },
]

describe('HealthBand', () => {
  it('draws the health as a band, each change holding until the next', () => {
    const wrapper = mount(HealthBand, { props: { now: NOW, worker: worker({ healthHistory: HISTORY }) } })
    const segments = wrapper.findAll('rect.segment')

    expect(segments.map(segment => segment.classes()[1])).toEqual(['good', 'bad', 'good'])
    /* 600 units for 6 hours: from 6:00 (clipped) to 9:00, 9:00 to 10:30, then until now */
    expect(segments.map(segment => Number(segment.attributes('width')))).toEqual([300, 150, 150])
    expect(Number(segments[0].attributes('x'))).toBe(0)
    expect(wrapper.get('svg').attributes('aria-label')).toBe('Health over the last 6 hours, healthy now')
  })

  it('tells the health under the pointer and since when', async () => {
    const wrapper = mount(HealthBand, { props: { now: NOW, worker: worker({ healthHistory: HISTORY }), large: true } })
    const svg = wrapper.get('svg')
    layOut(svg.element)

    await svg.trigger('mousemove', { clientX: 350 })
    const tooltip = wrapper.get('[role="tooltip"]')
    expect(tooltip.text()).toContain('Silent')
    expect(tooltip.text()).toContain('likely down')
    expect(wrapper.findAll('rect.segment')[1].classes()).toContain('active')

    await svg.trigger('mousemove', { clientX: 590 })
    expect(wrapper.get('[role="tooltip"]').text()).toContain('to now')
    await svg.trigger('mouseleave')
    expect(wrapper.find('[role="tooltip"]').exists()).toBe(false)
  })

  it('tells when no health was recorded', () => {
    const wrapper = mount(HealthBand, { props: { now: NOW, worker: worker({}) } })

    expect(wrapper.findAll('rect.segment')).toHaveLength(0)
    expect(wrapper.get('svg').attributes('aria-label')).toBe('No health recorded in the last 6 hours')
  })
})
