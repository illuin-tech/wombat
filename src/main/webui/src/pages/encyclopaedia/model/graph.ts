import type { AnchorGraph, GraphEdge, GraphNode } from '@/domain/termReconciliation'

/** A node where the graph draws it, with its label beside it. */
export interface PlacedNode {
  node: GraphNode
  x: number
  y: number
  label: string
  labelX: number
  labelY: number
  labelAnchor: 'start' | 'middle' | 'end'
  /** The link placing it, null for the root. */
  edge: GraphEdge | null
  /** Its vocabulary's colour, by index; null for a wombat term. */
  tone: number | null
}

export interface PlacedEdge {
  edge: GraphEdge
  x1: number
  y1: number
  x2: number
  y2: number
}

export interface GraphLayout {
  width: number
  height: number
  nodes: PlacedNode[]
  edges: PlacedEdge[]
}

const RING = 210
const FAN = 90
/* room on both sides for labels of up to 44 characters */
const WIDTH = 1240
const LABEL_LENGTH = 44
/** How many vocabulary colours the stylesheet defines, `graph-tone-0` onwards. */
export const TONES = 6

/** A term as written, cut in its middle when long, so that its vocabulary and its end stay readable. */
export function shortTerm(term: string): string {
  return term.length > LABEL_LENGTH ? `${term.slice(0, 20)}…${term.slice(-23)}` : term
}

/**
 * Lays a top anchor's graph out radially, as the review tool does: the root in the middle, its terms and variant
 * anchors on a ring around it, sharing the ring by weight (a variant anchor by its own terms), and each variant anchor's
 * terms fanned around it.
 */
export function layoutGraph(graph: AnchorGraph): GraphLayout {
  const cx = WIDTH / 2
  const cy = RING + FAN + 70
  const nodes = new Map(graph.nodes.map(node => [node.term, node]))
  const byHead = new Map<string, GraphEdge[]>()
  for (const edge of graph.edges) {
    if (!nodes.has(edge.term) || !nodes.has(edge.head)) continue
    byHead.set(edge.head, [...(byHead.get(edge.head) ?? []), edge])
  }
  const vocabularies = [...new Set(graph.nodes.filter(node => !node.anchor).map(node => node.vocabulary))].sort()
  const tone = (node: GraphNode): number | null => node.anchor ? null : vocabularies.indexOf(node.vocabulary) % TONES
  const placed: PlacedNode[] = []
  const edges: PlacedEdge[] = []
  const place = (node: GraphNode, x: number, y: number, angle: number, edge: GraphEdge | null): void => {
    const right = Math.cos(angle) >= 0
    placed.push({
      node, x, y, edge, tone: tone(node), label: shortTerm(node.term),
      labelX: x + (right ? 9 : -9), labelY: y + 4, labelAnchor: right ? 'start' : 'end',
    })
  }

  const items = (byHead.get(graph.root) ?? []).map(edge => {
    const children = nodes.get(edge.term)?.anchor ? byHead.get(edge.term) ?? [] : []
    return { edge, children, weight: nodes.get(edge.term)?.anchor ? 1.5 + 0.7 * children.length : 1 }
  })
  const total = items.reduce((sum, item) => sum + item.weight, 0)
  let at = -Math.PI / 2
  for (const item of items) {
    const span = 2 * Math.PI * item.weight / total
    const angle = at + span / 2
    at += span
    const x = cx + RING * Math.cos(angle)
    const y = cy + RING * Math.sin(angle)
    edges.push({ edge: item.edge, x1: cx, y1: cy, x2: x, y2: y })
    const fan = Math.min(span * 0.9, Math.PI * 0.9)
    item.children.forEach((child, index) => {
      const n = item.children.length
      const b = angle + (n === 1 ? 0 : -fan / 2 + fan * index / (n - 1))
      const mx = x + FAN * Math.cos(b)
      const my = y + FAN * Math.sin(b)
      edges.push({ edge: child, x1: x, y1: y, x2: mx, y2: my })
      place(nodes.get(child.term)!, mx, my, b, child)
    })
    /* a variant anchor's label sits across its edge, clear of its fan */
    place(nodes.get(item.edge.term)!, x, y, item.children.length > 0 ? angle + Math.PI / 2 : angle, item.edge)
  }
  const root = nodes.get(graph.root)
  if (root) placed.push({ node: root, x: cx, y: cy, edge: null, tone: null, label: shortTerm(root.term), labelX: cx, labelY: cy - 16, labelAnchor: 'middle' })
  return { width: WIDTH, height: 2 * cy, nodes: placed, edges }
}
