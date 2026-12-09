<script setup lang="ts">
import { isWombat } from '@/domain/term'
import { computed, ref, shallowRef, watch } from 'vue'
import { useRouter } from 'vue-router'
import type { AnchorGraph } from '@/domain/termReconciliation'
import { layoutGraph, type PlacedNode } from '@/pages/encyclopaedia/model/graph'
import { termLocation } from '@/pages/encyclopaedia/model/encyclopaedia'
import RuleReasons from '@/pages/encyclopaedia/components/RuleReasons.vue'

const props = defineProps<{ graph: AnchorGraph; format: string; current?: string }>()
const router = useRouter()
const layout = computed(() => layoutGraph(props.graph))
const base = computed(() => ({ x: 0, y: 0, w: layout.value.width, h: layout.value.height }))
const box = ref({ ...base.value })
/* shallow, so that it holds the layout's own node and compares to it */
const focused = shallowRef<PlacedNode | null>(null)
/* where the focused node's tooltip shows, in the window */
const tip = ref({ left: 0, top: 0 })
const TIP_WIDTH = 520
let drag: { x: number; y: number } | null = null
/* a drag ending on a node doesn't open it */
let dragged = false
const svg = ref<SVGSVGElement | null>(null)

watch(base, value => { box.value = { ...value } })

const viewBox = computed(() => `${box.value.x} ${box.value.y} ${box.value.w} ${box.value.h}`)
/* the flags about the focused node, an anchor by its key */
const focusedFlags = computed(() => {
  const node = focused.value?.node
  if (!node) return []
  return props.graph.flags.filter(flag => node.anchor ? flag.anchors.includes(node.key) : flag.terms.includes(node.term))
})

/* zooms around a point of the view, from an eighth of the graph's size to four times it */
function zoom(factor: number, px = 0.5, py = 0.5): void {
  const b = box.value
  const w = Math.min(base.value.w * 4, Math.max(base.value.w / 8, b.w / factor))
  const h = w * b.h / b.w
  box.value = { x: b.x + (b.w - w) * px, y: b.y + (b.h - h) * py, w, h }
}

function onWheel(event: WheelEvent): void {
  focused.value = null
  const rect = svg.value?.getBoundingClientRect()
  if (!rect) return
  zoom(Math.exp(-event.deltaY * (event.deltaMode ? 0.05 : 0.0025)), (event.clientX - rect.left) / rect.width, (event.clientY - rect.top) / rect.height)
}

function onPointerDown(event: PointerEvent): void {
  drag = { x: event.clientX, y: event.clientY }
  dragged = false
}

function onPointerMove(event: PointerEvent): void {
  const rect = svg.value?.getBoundingClientRect()
  if (!drag || !rect) return
  if (Math.hypot(event.clientX - drag.x, event.clientY - drag.y) > 2) {
    dragged = true
    focused.value = null
  }
  box.value = {
    ...box.value,
    x: box.value.x - (event.clientX - drag.x) * box.value.w / rect.width,
    y: box.value.y - (event.clientY - drag.y) * box.value.h / rect.height,
  }
  drag = { x: event.clientX, y: event.clientY }
}

function onKey(event: KeyboardEvent): void {
  const step = { ArrowLeft: [-0.1, 0], ArrowRight: [0.1, 0], ArrowUp: [0, -0.1], ArrowDown: [0, 0.1] }[event.key]
  if (step) {
    event.preventDefault()
    box.value = { ...box.value, x: box.value.x + step[0] * box.value.w, y: box.value.y + step[1] * box.value.h }
  }
  else if (event.key === '+' || event.key === '=') zoom(1.4)
  else if (event.key === '-') zoom(1 / 1.4)
  else if (event.key === '0') box.value = { ...base.value }
}

/* the tooltip beside the pointer, or beside the node focused from the keyboard, kept within the window */
function show(placed: PlacedNode, event: MouseEvent | FocusEvent): void {
  focused.value = placed
  let x: number
  let y: number
  if (event instanceof MouseEvent) {
    x = event.clientX
    y = event.clientY
  }
  else {
    const rect = (event.currentTarget as Element).getBoundingClientRect()
    x = rect.right
    y = rect.bottom
  }
  tip.value = { left: Math.max(8, Math.min(x + 14, window.innerWidth - TIP_WIDTH - 8)), top: y + 14 > window.innerHeight - 160 ? Math.max(8, y - 160) : y + 14 }
}

function hide(): void {
  focused.value = null
}

function open(placed: PlacedNode): void {
  if (dragged) return
  void router.push(termLocation(props.format, placed.node.term))
}

function linkText(placed: PlacedNode): string {
  if (!placed.edge) return 'The anchor: a wombat term'
  return placed.edge.kind === 'same'
    ? `Same as ${placed.edge.head}`
    : `Variant of ${placed.edge.head} (${placed.edge.relation ?? 'variant'})`
}
</script>

<template>
  <div class="anchor-graph">
    <div class="anchor-graph-tools" role="group" aria-label="Zoom">
      <span class="page-desc anchor-graph-legend">Squares are wombat terms, dots are terms coloured by vocabulary. A solid line means the same thing, a dashed line a variant. Hover a node for details, click it to open it. Scroll to zoom, drag to move.</span>
      <button class="btn-reset" type="button" aria-label="Zoom in" @click="zoom(1.4)">+</button>
      <button class="btn-reset" type="button" aria-label="Zoom out" @click="zoom(1 / 1.4)">−</button>
      <button class="btn-reset" type="button" @click="box = { ...base }">Reset</button>
    </div>
    <svg
      ref="svg"
      class="anchor-graph-canvas"
      :viewBox="viewBox"
      role="group"
      :aria-label="`Links of ${graph.root}`"
      tabindex="0"
      @wheel.prevent="onWheel"
      @pointerdown="onPointerDown"
      @pointermove="onPointerMove"
      @pointerup="drag = null"
      @pointerleave="drag = null; hide()"
      @keydown="onKey"
    >
      <g v-for="(placed, index) in layout.edges" :key="`e${index}`">
        <line :x1="placed.x1" :y1="placed.y1" :x2="placed.x2" :y2="placed.y2" :class="['graph-edge', `graph-edge-${placed.edge.kind}`]" />
        <text
          v-if="placed.edge.kind === 'variant' && placed.edge.relation"
          class="graph-relation"
          :x="(placed.x1 + placed.x2) / 2"
          :y="(placed.y1 + placed.y2) / 2 - 4"
          text-anchor="middle"
        >{{ placed.edge.relation }}</text>
      </g>
      <g
        v-for="placed in layout.nodes"
        :key="placed.node.term"
        class="graph-node"
        tabindex="0"
        role="link"
        :aria-label="`${placed.node.term}: ${linkText(placed)}`"
        @mouseenter="show(placed, $event)"
        @mouseleave="hide"
        @focus="show(placed, $event)"
        @blur="hide"
        @click="open(placed)"
        @keydown.enter="open(placed)"
      >
        <circle v-if="placed.node.term === current" :cx="placed.x" :cy="placed.y" r="13" class="graph-current" />
        <rect v-if="placed.node.anchor" :x="placed.x - 8" :y="placed.y - 8" width="16" height="16" rx="3" class="graph-anchor" />
        <circle v-else :cx="placed.x" :cy="placed.y" r="5.5" :class="`graph-tone-${placed.tone}`" />
        <text :x="placed.labelX" :y="placed.labelY" :text-anchor="placed.labelAnchor" :class="['graph-label', { 'graph-label-anchor': placed.node.anchor }]">{{ placed.label }}</text>
      </g>
    </svg>
    <div v-if="focused" class="floating-tip" role="tooltip" :style="{ left: `${tip.left}px`, top: `${tip.top}px`, width: `${TIP_WIDTH}px` }">
      <code class="tech-name" :class="{ 'wombat-mark': isWombat(focused.node.term) }">{{ focused.node.term }}</code>
      <span v-if="focused.node.name">{{ focused.node.name }}</span>
      <span>{{ linkText(focused) }}</span>
      <RuleReasons v-if="focused.edge" :placed-by="focused.edge.placedBy" />
      <span v-for="(flag, index) in focusedFlags" :key="index" :class="flag.severity === 'WARN' ? 'form-error' : 'page-desc'"><code class="tech-name">{{ flag.rule }}</code> {{ flag.category }}: {{ flag.note }}</span>
    </div>
  </div>
</template>
