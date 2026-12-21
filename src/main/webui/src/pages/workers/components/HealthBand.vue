<script setup lang="ts">
import { computed, ref } from 'vue'
import type { WorkerStatus } from '@/domain/worker'
import { asUserDate } from '@/services/format/formatters'
import { HEALTH_HINTS, HEALTH_LABELS, HEALTH_TONES, healthSegments } from '@/pages/workers/model/workerHealth'
import { hourTicks, instantAt, timeline, tooltipAt, xOf } from '@/pages/workers/model/historyChart'

/**
 * The health of a worker over the last 6 hours, as a band: each change holds until the next. Hovering tells the health
 * under the pointer and since when. `large` stretches it to its box, with the hours below.
 */
const props = defineProps<{ worker: WorkerStatus; now: Date; large?: boolean }>()

const WIDTH = 600
const height = computed(() => (props.large ? 16 : 8))
const line = computed(() => timeline(props.now.getTime(), WIDTH))

const segments = computed(() => healthSegments(props.worker, line.value.now).map(segment => ({
  ...segment,
  x: xOf(line.value, segment.start),
  width: Math.max(1, xOf(line.value, segment.end) - xOf(line.value, segment.start)),
  tone: HEALTH_TONES[segment.health],
})))

const hovered = ref<{ index: number; left: number; top: number } | null>(null)
const active = computed(() => (hovered.value ? segments.value[hovered.value.index] : null))

function hover(event: MouseEvent): void {
  const box = (event.currentTarget as SVGElement).getBoundingClientRect()
  const offset = event.clientX - box.left
  const at = instantAt(line.value, offset, box.width)
  const index = segments.value.findIndex(segment => at >= segment.start && at <= segment.end)
  hovered.value = index < 0 ? null : { index, ...tooltipAt(event.clientX, box.bottom) }
}

const summary = computed(() => {
  const last = segments.value.at(-1)
  return last ? `Health over the last 6 hours, ${HEALTH_LABELS[last.health].toLowerCase()} now` : 'No health recorded in the last 6 hours'
})
</script>

<template>
  <div class="health-band" :class="{ large }">
    <svg
      :viewBox="`0 0 ${WIDTH} ${height}`" preserveAspectRatio="none" :height="height" role="img" :aria-label="summary"
      @mousemove="hover" @mouseleave="hovered = null"
    >
      <rect class="track" x="0" y="0" :width="WIDTH" :height="height" />
      <rect
        v-for="(segment, index) in segments" :key="segment.start" class="segment" :class="[segment.tone, { active: hovered?.index === index }]"
        :x="segment.x" y="0" :width="segment.width" :height="height"
      />
    </svg>
    <div v-if="large" class="history-axis">
      <span v-for="tick in hourTicks(line)" :key="tick.at" :style="{ left: `${(tick.x / WIDTH) * 100}%` }">{{ tick.label }}</span>
    </div>
    <div v-if="active && hovered" class="history-tooltip" role="tooltip" :style="{ left: `${hovered.left}px`, top: `${hovered.top}px` }">
      <strong>{{ HEALTH_LABELS[active.health] }}</strong>
      <span>from {{ asUserDate(new Date(active.start).toISOString()) }}</span>
      <span>to {{ active.end === line.now ? 'now' : asUserDate(new Date(active.end).toISOString()) }}</span>
      <span v-if="large" class="history-tooltip-hint">{{ HEALTH_HINTS[active.health] }}</span>
    </div>
  </div>
</template>

<style scoped>
.health-band { position: relative; width: 120px; }
.health-band.large { width: 100%; padding-bottom: 16px; }
.health-band svg { display: block; width: 100%; border-radius: 2px; cursor: crosshair; }
.track { fill: var(--surface2); }
.segment { opacity: 0.85; }
.segment.active { opacity: 1; }
.segment.good { fill: var(--accent-green); }
.segment.warn { fill: var(--accent-yellow); }
.segment.bad { fill: var(--accent-orange); }
</style>
