<script setup lang="ts">
import { computed } from 'vue'
import type { AnchorGraph } from '@/domain/termReconciliation'
import { layoutGraph } from '@/pages/encyclopaedia/model/graph'

const props = defineProps<{ graph: AnchorGraph; current?: string }>()
const emit = defineEmits<{ open: [] }>()
const layout = computed(() => layoutGraph(props.graph))
/* the labels' room on both sides, which a preview without labels doesn't need */
const viewBox = computed(() => `200 0 ${layout.value.width - 400} ${layout.value.height}`)
</script>

<template>
  <button class="anchor-graph-preview" type="button" :aria-label="`Show the graph of ${graph.root}`" @click="emit('open')">
    <svg :viewBox="viewBox" aria-hidden="true">
      <line
        v-for="(placed, index) in layout.edges"
        :key="index"
        :x1="placed.x1" :y1="placed.y1" :x2="placed.x2" :y2="placed.y2"
        :class="['graph-edge', `graph-edge-${placed.edge.kind}`]"
      />
      <template v-for="placed in layout.nodes" :key="placed.node.term">
        <circle v-if="placed.node.term === current" :cx="placed.x" :cy="placed.y" r="18" class="graph-current" />
        <rect v-if="placed.node.anchor" :x="placed.x - 10" :y="placed.y - 10" width="20" height="20" rx="4" class="graph-anchor" />
        <circle v-else :cx="placed.x" :cy="placed.y" r="8" :class="`graph-tone-${placed.tone}`" />
      </template>
    </svg>
    <span class="page-desc">Click to enlarge</span>
  </button>
</template>
