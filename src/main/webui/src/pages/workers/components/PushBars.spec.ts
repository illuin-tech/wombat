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
import PushBars from './PushBars.vue'

const PUSHES = [
  { window: '2026-01-01T09:55:00Z', at: '2026-01-01T10:00:00Z', saved: 40, lost: 0 },
  { window: '2026-01-01T10:55:00Z', at: '2026-01-01T11:00:00Z', saved: 10, lost: 10 },
  { window: '2026-01-01T11:50:00Z', at: '2026-01-01T11:55:00Z', saved: 0, lost: 5 },
]

describe('PushBars', () => {
  it('draws a bar per push, as high as its series, colored by whether all were saved', () => {
    const wrapper = mount(PushBars, { props: { now: NOW, worker: worker({ pushes: PUSHES }) } })
    const bars = wrapper.findAll('rect.bar')

    expect(bars.map(bar => bar.classes()[1])).toEqual(['good', 'warn', 'bad'])
    expect(Number(bars[0].attributes('height'))).toBeGreaterThan(Number(bars[1].attributes('height')))
    expect(Number(bars[1].attributes('height'))).toBeGreaterThan(Number(bars[2].attributes('height')))
    expect(Number(bars[0].attributes('x'))).toBeLessThan(Number(bars[1].attributes('x')))
    expect(wrapper.get('svg').attributes('aria-label')).toBe('3 pushes in the last 6 hours, 2 with lost series')
    expect(wrapper.find('.history-axis').exists()).toBe(false)
  })

  it('tells the push nearest the pointer, and nothing away from any', async () => {
    const wrapper = mount(PushBars, { props: { now: NOW, worker: worker({ pushes: PUSHES }), large: true } })
    const svg = wrapper.get('svg')
    layOut(svg.element)

    await svg.trigger('mousemove', { clientX: 502 })
    const tooltip = wrapper.get('[role="tooltip"]')
    expect(tooltip.text()).toContain('20 series')
    expect(tooltip.text()).toContain('10 saved, 10 lost')
    expect(wrapper.findAll('rect.bar')[1].classes()).toContain('active')

    await svg.trigger('mousemove', { clientX: 200 })
    expect(wrapper.find('[role="tooltip"]').exists()).toBe(false)

    await svg.trigger('mousemove', { clientX: 400 })
    expect(wrapper.get('[role="tooltip"]').text()).toContain('40 series')
    await svg.trigger('mouseleave')
    expect(wrapper.find('[role="tooltip"]').exists()).toBe(false)
  })

  it('labels the hours and the highest series count when large', () => {
    const wrapper = mount(PushBars, { props: { now: NOW, worker: worker({ pushes: PUSHES }), large: true } })

    expect(wrapper.findAll('.history-axis span').map(tick => tick.text())).toEqual(['06:00', '07:00', '08:00', '09:00', '10:00', '11:00', '12:00'])
    expect(wrapper.get('.push-bars-max').text()).toBe('40 series')
  })

  it('tells when the worker pushed nothing', () => {
    const wrapper = mount(PushBars, { props: { now: NOW, worker: worker({}) } })

    expect(wrapper.findAll('rect.bar')).toHaveLength(0)
    expect(wrapper.get('svg').attributes('aria-label')).toBe('No push in the last 6 hours')
  })
})
