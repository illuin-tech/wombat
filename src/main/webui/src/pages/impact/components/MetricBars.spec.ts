import {describe, expect, it, vi} from 'vitest'
import {mount} from '@vue/test-utils'
import {defineComponent} from 'vue'
import {aggregate, type ServiceImpact} from '@/pages/impact/model/aggregate'
import MetricBars from '@/pages/impact/components/MetricBars.vue'

vi.mock('@/layout/theme/useTheme', () => ({
  useTheme: () => ({isDark: {value: false}}),
}))

const ChartCanvasStub = defineComponent({
  name: 'ChartCanvas',
  props: ['type', 'data', 'options'],
  template: '<canvas />',
})

function service(name: string): ServiceImpact {
  return {
    assetName: 'A',
    service: name,
    label: `A / ${name}`,
    assetType: {namespace: 'test', localName: 'container', name: 'Container', regime: 'MEASURED', family: 'KUBERNETES_CONTAINER'},
    footprint: {gwp: null, pe: null, adp: null, energy: null},
  }
}

describe('MetricBars', () => {
  it('keeps every service label and allocates space for wrapped labels', async () => {
    const model = {...aggregate([], []), serviceImpacts: ['wombat', 'boaviztapi', 'ecologits'].map(service)}
    const wrapper = mount(MetricBars, {props: {model}, global: {stubs: {ChartCanvas: ChartCanvasStub}}})

    for (const chart of wrapper.findAllComponents(ChartCanvasStub)) {
      const options = chart.props('options')
      expect(options.scales.y.ticks.autoSkip).toBe(false)
      expect(options.scales.y.ticks.callback(1)).toEqual(['boaviztapi'])
      expect(options.scales.x.ticks.maxRotation).toBe(0)
    }

    const heightOf = (selector: string) => parseFloat(wrapper.get(selector).attributes('style')?.match(/height:\s*([\d.]+)px/)?.[1] ?? '0')
    const originalHeight = heightOf('.hbar-inner')
    await wrapper.setProps({model: {...model, serviceImpacts: [service('a long service name with several words'), service('second'), service('third')]}})
    expect(heightOf('.hbar-inner')).toBeGreaterThan(originalHeight)

    await wrapper.setProps({model: {...model, serviceImpacts: Array.from({length: 30}, (_, i) => service(`service-${i}`))}})
    expect(heightOf('.hbar-inner')).toBeGreaterThan(320)
    expect(heightOf('.chart-wrap.hbar')).toBe(320)
    wrapper.unmount()
  })
})
