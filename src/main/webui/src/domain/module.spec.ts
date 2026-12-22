import { describe, expect, it } from 'vitest'
import { assetTypesByName, isAssetModule, type ModuleMetadata } from './module'

const prometheus: ModuleMetadata = {
  kind: 'asset',
  type: { namespace: 'tech.illuin.wombat-module', localName: 'llm-prometheus', name: 'tech.illuin.wombat-module.llm-prometheus', regime: 'MEASURED', family: 'LLM' },
  profileClass: 'LLMPrometheusProfile', enabled: true, creatable: true, description: null,
}
const ecologits: ModuleMetadata = {
  kind: 'family',
  type: { namespace: 'tech.illuin.wombat-module', localName: 'ecologits', name: 'tech.illuin.wombat-module.ecologits', family: 'LLM' },
  profileClass: null, enabled: true, creatable: false, description: null,
}

describe('family modules', () => {
  it('define no asset type', () => {
    expect(isAssetModule(prometheus)).toBe(true)
    expect(isAssetModule(ecologits)).toBe(false)
    expect([...assetTypesByName([prometheus, ecologits]).keys()]).toEqual(['tech.illuin.wombat-module.llm-prometheus'])
  })
})
