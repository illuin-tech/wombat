import { describe, expect, it } from 'vitest'
import { aggregate, lifetimeHours, totalValue } from '@/pages/impact/model/aggregate'
import type { AssetType } from '@/domain/environment'
import type { AssetImpact, Footprint, KubernetesImpact, LLMImpact, ProfileOrigin, TimeRangeJson } from '@/domain/impact'

const K8S_TYPE: AssetType = { namespace: 'tech.illuin.wombat-module', localName: 'kubernetes-api', name: 'tech.illuin.wombat-module.kubernetes-api', regime: 'MEASURED', family: 'KUBERNETES_CONTAINER' }
const LLM_TYPE: AssetType = { namespace: 'tech.illuin.wombat-module', localName: 'llm-static', name: 'tech.illuin.wombat-module.llm-static', regime: 'MODELED', family: 'LLM' }
const DECLARED: ProfileOrigin = { name: 'DECLARED', label: 'Declared', description: 'The server profile is the one declared on the asset' }
const RESOURCE_QUOTAS: ProfileOrigin = { name: 'RESOURCE_QUOTAS', label: 'Inferred from resource quotas', description: 'The hardware is inferred from the resource quotas of the namespaces' }

function footprint(gwp: number, pe: number, adp: number, energy = 0): Footprint {
  const impact = (unit: string, value: number) => ({ unit, description: '', embedded: { value: 0 }, use: { value } })
  return { gwp: impact('kgCO2eq', gwp), pe: impact('MJ', pe), adp: impact('kgSbeq', adp), energy: impact('kWh', energy) }
}

function llm(serviceId: string, fp: Footprint, tokens: number, requests: number): LLMImpact {
  return {
    serviceId, assetType: LLM_TYPE, profile: {}, provider: 'mistralai', model: serviceId, location: 'FRA', footprint: fp,
    tokens: { OUTPUT: tokens }, requestCount: requests,
  }
}

function k8s(serviceId: string, fp: Footprint): KubernetesImpact {
  return {
    serviceId, assetType: K8S_TYPE, footprint: fp, share: 0.5,
    profile: { provider: 'aws', instanceType: 'c5.large', location: 'FRA', lifespan: '5y' },
    location: { id: 'test-cluster', namespace: 'test-ns' },
    serverSpecification: { vcpu: 8, memory: 16, ssdStorage: null, hddStorage: null, gpuUnits: null, platform: null },
    loadPercent: 25, nodeCount: 1,
  }
}

function asset(id: string, serviceImpacts: AssetImpact['serviceImpacts'], evaluation: Partial<AssetImpact> = {}): AssetImpact {
  return {
    assetIdentity: { id, environmentId: 'test', type: serviceImpacts[0]?.assetType.name ?? K8S_TYPE.name }, footprint: footprint(0, 0, 0), serviceImpacts,
    provider: 'BOAVIZTA', range: null, profileOrigin: DECLARED, warnings: [], ...evaluation,
  }
}

/* 30 days, so a year holds 365 / 30 of it */
const THIRTY_DAYS: TimeRangeJson = { start: '2026-01-01T00:00:00Z', end: '2026-01-31T00:00:00Z' }

const impacts = [
  asset('llm', [llm('mistral-large-latest', footprint(1.5, 3, 0.1, 0.2), 1500, 10), llm('mistral-small-latest', footprint(0.5, 1, 0.05, 0.2), 500, 20)], { range: THIRTY_DAYS }),
  asset('cluster', [k8s('api', footprint(4, 8, 0.2, 1)), k8s('worker', footprint(2, 4, 0.1, 0.5))], {
    activity: { regime: 'MEASURED', serviceIds: [], range: THIRTY_DAYS, cpuUsage: { type: 'nanocores', nanocores: 2e9 }, containerShares: {}, containerLocations: {} },
  }),
]
const assets = [{ id: 'llm', name: 'LLM asset', type: LLM_TYPE.name }, { id: 'cluster', name: 'Cluster', type: K8S_TYPE.name }]

describe('aggregate (EnvironmentImpact)', () => {
  it('sums a token kind over the services that measure it, and leaves it out when none does', () => {
    const [large, small] = (impacts[0].serviceImpacts as LLMImpact[])
    const prompted = { ...impacts[0], serviceImpacts: [{ ...large, tokens: { INPUT: 9000, OUTPUT: 1500 } }, small] }
    const panel = aggregate([prompted], assets).llmPanels[0]
    expect(panel.inputTokenCount).toBe(9000)
    expect(panel.cachedInputTokenCount).toBeNull()
    expect(panel.outputTokenCount).toBe(2000)
  })

  it('consolidates a multi-service LLM asset and sums its totals', () => {
    const model = aggregate([impacts[0]], assets)
    expect(model.llmPanels).toHaveLength(1)
    const panel = model.llmPanels[0]
    expect(panel.name).toBe('LLM asset')
    expect(panel.serviceIds).toEqual(['mistral-large-latest', 'mistral-small-latest'])
    expect(panel.outputTokenCount).toBe(2000)
    expect(panel.inputTokenCount).toBeNull()
    expect(panel.requestCount).toBe(30)
    expect(panel.requestPerYear).toBe(365)
    expect(panel.gwpTotal.value).toBeCloseTo(2.0, 4)
    expect(panel.energyTotal).toEqual({ value: expect.closeTo(0.4, 6), unit: 'kWh' })
    expect(panel.gwpPerRequest.value).toBeCloseTo(2 / 30, 6)
    expect(panel.provider).toBe('mistralai')
    expect(panel.model).toBe('mistral-large-latest, mistral-small-latest')
    expect(panel.location).toBe('FRA')
  })

  it('scales the requests of an LLM asset to a year only when its period is known', () => {
    const withoutRange = aggregate([asset('llm', impacts[0].serviceImpacts)], assets).llmPanels[0]
    expect(withoutRange.requestCount).toBe(30)
    expect(withoutRange.requestPerYear).toBe(0)
  })

  it('gives each service its activity over its asset period', () => {
    const model = aggregate(impacts, assets)
    const activity = (label: string) => model.serviceImpacts.find(service => service.label === label)?.activity
    expect(activity('LLM asset / mistral-large-latest')).toMatchObject({ kind: 'llm', outputTokenCount: 1500, outputTokensPerDay: 50, requestsPerDay: expect.closeTo(1 / 3, 6) })
    /* A share of 0.5 of 25 % of 8 vCPU */
    expect(activity('Cluster / api')).toMatchObject({ kind: 'kubernetes', cpuShare: 0.5, cpuUsageCores: 1 })
  })

  it('splits Docker and LLM totals, sorts services by GWP and computes shares', () => {
    const model = aggregate(impacts, assets)
    expect(totalValue(model.globalImpact.gwp)).toBeCloseTo(8, 6)
    expect(totalValue(model.dockerImpact.gwp)).toBeCloseTo(6, 6)
    expect(totalValue(model.llmImpact.gwp)).toBeCloseTo(2, 6)
    expect(model.serviceImpacts.map(service => service.label)).toEqual([
      'Cluster / api', 'Cluster / worker', 'LLM asset / mistral-large-latest', 'LLM asset / mistral-small-latest',
    ])
    expect(model.impactShares.get('Cluster / api')).toBeCloseTo(0.5, 6)
    expect([...model.impactShares.values()].reduce((a, b) => a + b, 0)).toBeCloseTo(1, 6)
    expect(model.assetCount).toBe(2)
    expect(model.serviceCount).toBe(4)
    expect(model.dockerServiceCount).toBe(2)
    expect(model.llmServiceCount).toBe(2)
    expect(model.allServices).toEqual(['api', 'mistral-large-latest', 'mistral-small-latest', 'worker'])
  })

  it('builds the Kubernetes panel from the first impact', () => {
    const panel = aggregate(impacts, assets).kubernetesPanels[0]
    expect(panel.instanceType).toBe('c5.large')
    expect(panel.location).toBe('FRA')
    expect(panel.lifespan).toBe(43_800)
    expect(panel.clusters).toEqual([{ id: 'test-cluster', namespace: 'test-ns' }])
    expect(panel.load).toEqual({ cpuUsageCores: 2, loadPercent: 25, nodeCount: 1 })
    expect(panel.energyTotal).toEqual({ value: expect.closeTo(1.5, 6), unit: 'kWh' })
    expect(panel.profileOrigin).toEqual(DECLARED)
    expect(panel.warnings).toEqual([])
  })

  it('carries where an inferred profile comes from and what it assumed', () => {
    const warnings = ['Sized after the resource quotas of namespaces payments: a slice of the cluster, not its nodes', 'No location set, the world average is assumed']
    const impact = asset('cluster', [{
      ...k8s('api', footprint(1, 1, 1)),
      profile: { location: 'WOR', lifespan: '5y', cpu: { units: 1, coreUnits: 4 }, ram: { units: 1, capacity: 16 } },
    }], { profileOrigin: RESOURCE_QUOTAS, warnings })

    const panel = aggregate([impact], assets).kubernetesPanels[0]
    expect(panel.profileOrigin).toEqual(RESOURCE_QUOTAS)
    expect(panel.warnings).toEqual(warnings)
    // A bare server profile has neither provider nor instance type
    expect(panel.provider).toBeNull()
    expect(panel.instanceType).toBeNull()
    expect(panel.location).toBe('WOR')
  })

  it('does not read a kebab-case instance type from a server profile', () => {
    const impact = asset('cluster', [{
      ...k8s('api', footprint(1, 1, 1)),
      profile: { provider: 'aws', 'instance-type': 'legacy-c5.large' },
    }])

    expect(aggregate([impact], assets).kubernetesPanels[0].instanceType).toBeNull()
  })

  it('narrows to the requested services while keeping every service in the picker', () => {
    const model = aggregate(impacts, assets, ['worker', 'unknown'])
    expect(model.includedServices).toEqual(['worker'])
    expect(model.allServices).toHaveLength(4)
    expect(model.llmPanels).toEqual([])
    expect(totalValue(model.globalImpact.gwp)).toBeCloseTo(2, 6)
    expect(model.impactShares.get('Cluster / worker')).toBe(1)
  })

  it('returns zero footprints when nothing is evaluated', () => {
    const model = aggregate([], [])
    expect(model.globalImpact.gwp?.unit).toBe('kgCO2eq')
    expect(totalValue(model.globalImpact.gwp)).toBe(0)
    expect(model.assetPanels).toEqual([])
  })

  it('reads lifespans as Lifetime.asHours', () => {
    expect(lifetimeHours('43800')).toBe(43_800)
    expect(lifetimeHours('30d')).toBe(720)
    expect(lifetimeHours('1m')).toBe(730)
    expect(lifetimeHours(undefined)).toBe(0)
  })
})
