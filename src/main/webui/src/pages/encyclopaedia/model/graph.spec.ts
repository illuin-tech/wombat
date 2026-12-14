import { describe, expect, it } from 'vitest'
import type { AnchorGraph, GraphEdge, GraphNode } from '@/domain/termReconciliation'
import { layoutGraph, shortTerm } from '@/pages/encyclopaedia/model/graph'

const node = (term: string, anchor = false): GraphNode => ({
  term, anchor, vocabulary: anchor ? 'wombat' : term.split(':')[0], key: term.split(':').slice(1).join(':'), name: null,
})
const edge = (term: string, head: string, kind: 'same' | 'variant' = 'same', relation: string | null = null): GraphEdge => ({
  term, head, kind, relation, placedBy: [{ rule: 'L4', why: '' }],
})

/* qwen3-32b with two same terms, and its snapshot anchor holding two terms */
const GRAPH: AnchorGraph = {
  root: 'wombat:qwen3-32b',
  nodes: [
    node('wombat:qwen3-32b', true), node('hf:Qwen/Qwen3-32B'), node('modelsdev:alibaba/qwen3-32b'),
    node('wombat:qwen3-32b-2504', true), node('openrouter:qwen/qwen3-32b-04-28'), node('ecologits:qwen3-32b-2504'),
  ],
  edges: [
    edge('hf:Qwen/Qwen3-32B', 'wombat:qwen3-32b'),
    edge('modelsdev:alibaba/qwen3-32b', 'wombat:qwen3-32b'),
    edge('wombat:qwen3-32b-2504', 'wombat:qwen3-32b', 'variant', 'snapshot'),
    edge('openrouter:qwen/qwen3-32b-04-28', 'wombat:qwen3-32b-2504'),
    edge('ecologits:qwen3-32b-2504', 'wombat:qwen3-32b-2504'),
  ],
  flags: [],
}

describe('layoutGraph', () => {
  it('places the root in the middle, its links on a ring, and a variant anchor\'s terms fanned around it', () => {
    const layout = layoutGraph(GRAPH)
    const at = (term: string) => layout.nodes.find(placed => placed.node.term === term)!
    const root = at('wombat:qwen3-32b')
    const distance = (a: { x: number; y: number }, b: { x: number; y: number }) => Math.hypot(a.x - b.x, a.y - b.y)

    expect(layout.nodes).toHaveLength(6)
    expect(layout.edges).toHaveLength(5)
    expect(root).toMatchObject({ x: layout.width / 2, y: layout.height / 2, labelAnchor: 'middle', edge: null })
    expect(distance(at('hf:Qwen/Qwen3-32B'), root)).toBeCloseTo(210)
    expect(distance(at('wombat:qwen3-32b-2504'), root)).toBeCloseTo(210)
    expect(distance(at('ecologits:qwen3-32b-2504'), at('wombat:qwen3-32b-2504'))).toBeCloseTo(90)
    expect(at('wombat:qwen3-32b-2504').edge?.relation).toBe('snapshot')
  })

  it('colours terms by vocabulary and leaves wombat terms uncoloured', () => {
    const tones = new Map(layoutGraph(GRAPH).nodes.map(placed => [placed.node.term, placed.tone]))

    expect(tones.get('wombat:qwen3-32b')).toBeNull()
    expect(new Set(['hf:Qwen/Qwen3-32B', 'modelsdev:alibaba/qwen3-32b', 'openrouter:qwen/qwen3-32b-04-28', 'ecologits:qwen3-32b-2504'].map(term => tones.get(term))).size).toBe(4)
  })

  it('puts the label of a term on the ring on its outer side', () => {
    const layout = layoutGraph(GRAPH)

    for (const placed of layout.nodes.filter(placed => placed.edge?.head === GRAPH.root && !placed.node.anchor))
      expect(placed.labelAnchor).toBe(placed.x >= layout.width / 2 ? 'start' : 'end')
  })

  it('draws nothing around a root no link reaches', () => {
    expect(layoutGraph({ root: 'wombat:alone', nodes: [node('wombat:alone', true)], edges: [], flags: [] }).nodes).toHaveLength(1)
  })
})

describe('shortTerm', () => {
  it('keeps a short term, and cuts a long one in its middle', () => {
    expect(shortTerm('hf:Qwen/Qwen3-32B')).toBe('hf:Qwen/Qwen3-32B')
    expect(shortTerm('hf:unsloth/Qwen3-Coder-480B-A35B-Instruct-GGUF-UD-Q4_K_XL')).toHaveLength(44)
  })
})
