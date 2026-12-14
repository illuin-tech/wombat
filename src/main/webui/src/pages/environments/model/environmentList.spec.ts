import { describe, expect, it } from 'vitest'
import type { AssetType, EnvironmentInfo } from '@/domain/environment'
import { familyCounts } from './environmentList'

const llm: AssetType = { namespace: 'n', localName: 'llm-static', name: 'n.llm-static', regime: 'MODELED', family: 'LLM' }
const kube: AssetType = { namespace: 'n', localName: 'kubernetes-static', name: 'n.kubernetes-static', regime: 'MODELED', family: 'KUBERNETES_CONTAINER' }
const types = new Map([[llm.name, llm], [kube.name, kube]])

describe('environment list', () => {
  it('counts assets per family', () => {
    const environment: EnvironmentInfo = {
      id: 'e', name: 'E',
      assets: [{ id: 'a', type: llm.name }, { id: 'b', type: kube.name }, { id: 'c', type: llm }, { id: 'd', type: 'n.gone' }],
    }
    expect(familyCounts(environment, types)).toEqual([
      { family: 'KUBERNETES_CONTAINER', count: 1 },
      { family: 'LLM', count: 2 },
      { family: 'UNKNOWN', count: 1 },
    ])
    expect(familyCounts({ id: 'empty', name: null, assets: [] }, types)).toEqual([])
  })
})
