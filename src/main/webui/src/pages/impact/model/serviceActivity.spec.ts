import { describe, expect, it } from 'vitest'
import { rangeHours, serviceActivity } from '@/pages/impact/model/serviceActivity'
import type { AssetType } from '@/domain/environment'
import type { CPUUsage, Footprint, KubernetesActivityData, KubernetesImpact, LLMImpact, TimeRangeJson } from '@/domain/impact'

const K8S_TYPE: AssetType = { namespace: 'tech.illuin.wombat-module', localName: 'kubernetes-api', name: 'tech.illuin.wombat-module.kubernetes-api', regime: 'MEASURED', family: 'KUBERNETES_CONTAINER' }
const LLM_TYPE: AssetType = { namespace: 'tech.illuin.wombat-module', localName: 'llm-static', name: 'tech.illuin.wombat-module.llm-static', regime: 'MODELED', family: 'LLM' }
const FOOTPRINT: Footprint = { gwp: null, pe: null, adp: null, energy: null }
const TEN_DAYS: TimeRangeJson = { start: '2026-01-01T00:00:00Z', end: '2026-01-11T00:00:00Z' }

function llm(outputTokenCount: number, requestCount: number): LLMImpact {
  return {
    serviceId: 'chat', assetType: LLM_TYPE, profile: {}, provider: 'mistralai', model: 'mistral-large-latest', location: 'FRA', footprint: FOOTPRINT,
    tokens: { OUTPUT: outputTokenCount }, requestCount,
  }
}

function k8s(share: number, vcpu: number | null, nodeCount = 1): KubernetesImpact {
  return {
    serviceId: 'api', assetType: K8S_TYPE, footprint: FOOTPRINT, share, profile: null,
    location: { id: 'test-cluster', namespace: 'test-ns' },
    serverSpecification: { vcpu, memory: 16, ssdStorage: null, hddStorage: null, gpuUnits: null, platform: null },
    loadPercent: 25, nodeCount,
  }
}

function activity(cpuUsage: CPUUsage): KubernetesActivityData {
  return { regime: 'MEASURED', serviceIds: [], range: TEN_DAYS, cpuUsage, containerShares: {}, containerLocations: {} }
}

describe('serviceActivity', () => {
  it('averages the output tokens and requests of an LLM service per day and per request', () => {
    expect(serviceActivity(llm(5000, 20), TEN_DAYS)).toEqual({
      kind: 'llm', provider: 'mistralai', model: 'mistral-large-latest', location: 'FRA',
      inputTokenCount: null, cachedInputTokenCount: null, outputTokenCount: 5000, outputTokensPerDay: 500, requestCount: 20, requestsPerDay: 2, outputTokensPerRequest: 250,
    })
  })

  it('counts the input tokens of an LLM service whose source measures them', () => {
    const impact = { ...llm(5000, 20), tokens: { INPUT: 80000, CACHED_INPUT: 60000, OUTPUT: 5000 } }
    expect(serviceActivity(impact, TEN_DAYS)).toMatchObject({ inputTokenCount: 80000, cachedInputTokenCount: 60000, outputTokenCount: 5000 })
  })

  it('leaves out the output tokens and their means of an LLM service whose source measures none', () => {
    const impact = { ...llm(5000, 20), tokens: { INPUT: 80000 } }
    expect(serviceActivity(impact, TEN_DAYS)).toMatchObject({ outputTokenCount: null, outputTokensPerDay: null, outputTokensPerRequest: null })
  })

  it('leaves out the means per day when the period is unknown, empty or malformed', () => {
    for (const range of [null, { start: TEN_DAYS.start, end: TEN_DAYS.start }, { start: 'not a date', end: TEN_DAYS.end }]) {
      const activity = serviceActivity(llm(5000, 20), range)
      expect(activity).toMatchObject({ outputTokensPerDay: null, requestsPerDay: null, outputTokensPerRequest: 250 })
    }
  })

  it('leaves out the tokens per request of an LLM service without requests', () => {
    expect(serviceActivity(llm(0, 0), TEN_DAYS)).toMatchObject({ outputTokensPerDay: 0, requestsPerDay: 0, outputTokensPerRequest: null })
  })

  it('takes the share of its asset cores, as measured, for a Kubernetes service', () => {
    /* 2 cores measured for the asset */
    expect(serviceActivity(k8s(0.25, 8), TEN_DAYS, activity({ type: 'nanocores', nanocores: 2e9 }))).toEqual({
      kind: 'kubernetes', location: { id: 'test-cluster', namespace: 'test-ns' }, cpuShare: 0.25, cpuUsageCores: 0.5,
    })
  })

  it('counts every node of an asset whose CPU usage is a ratio of their capacity', () => {
    /* 25 % of each of 3 nodes of 8 vCPU is 6 cores for the asset, which inverting the load factor would read as 2 */
    expect(serviceActivity(k8s(0.25, 8, 3), TEN_DAYS, activity({ type: 'relative', ratio: 0.25 }))).toMatchObject({ cpuUsageCores: 1.5 })
  })

  it('leaves out the cores of a Kubernetes service when its asset cores cannot be told', () => {
    expect(serviceActivity(k8s(0.25, 8), TEN_DAYS)).toMatchObject({ cpuShare: 0.25, cpuUsageCores: null })
    expect(serviceActivity(k8s(0.25, null), TEN_DAYS, activity({ type: 'relative', ratio: 0.25 }))).toMatchObject({ cpuShare: 0.25, cpuUsageCores: null })
    expect(serviceActivity(k8s(0.25, null), TEN_DAYS, activity({ type: 'nanocores', nanocores: 2e9 }))).toMatchObject({ cpuUsageCores: 0.5 })
  })
})

describe('rangeHours', () => {
  it('measures a period, and an unknown one as empty', () => {
    expect(rangeHours(TEN_DAYS)).toBe(240)
    expect(rangeHours(null)).toBe(0)
  })
})
