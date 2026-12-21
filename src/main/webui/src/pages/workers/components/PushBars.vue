<script setup lang="ts">
import { computed, ref } from 'vue'
import type { WorkerStatus } from '@/domain/worker'
import { asUserDate } from '@/services/format/formatters'
import { pushSeries, pushTone } from '@/pages/workers/model/workerHealth'
import { hourTicks, instantAt, timeline, tooltipAt, xOf } from '@/pages/workers/model/historyChart'

/**
 * The pushes of a worker over the last 6 hours, as bars as high as their series, colored by whether all were saved. A
 * gap is a window the worker pushed nothing for, e.g. as it sampled nothing. Hovering tells the push nearest the pointer.
 * `large` stretches it to its box, with the hours below and the highest series count.
 */
const props = defineProps<{ worker: WorkerStatus; now: Date; large?: boolean }>()

const WIDTH = 600
const height = computed(() => (props.large ? 96 : 24))
const barWidth = computed(() => (props.large ? 5 : 12))
/* How far from a bar, in chart units, the pointer still picks it */
const REACH = 24
const line = computed(() => timeline(props.now.getTime(), WIDTH))

const maxSeries = computed(() => Math.max(1, ...props.worker.pushes.map(pushSeries)))

const bars = computed(() => props.worker.pushes
  .map(push => {
    const series = pushSeries(push)
    const barHeight = series === 0 ? 1 : Math.max(2, (series / maxSeries.value) * (height.value - 2))
    const center = xOf(line.value, Date.parse(push.at))
    return {
      push,
      series,
      center,
      x: Math.min(WIDTH - barWidth.value, Math.max(0, center - barWidth.value / 2)),
      y: height.value - barHeight,
      height: barHeight,
      tone: pushTone(push),
    }
  })
  .filter(bar => bar.center >= 0))

const hovered = ref<{ index: number; left: number; top: number } | null>(null)
const active = computed(() => (hovered.value ? bars.value[hovered.value.index] : null))

function hover(event: MouseEvent): void {
  const box = (event.currentTarget as SVGElement).getBoundingClientRect()
  const offset = event.clientX - box.left
  const x = xOf(line.value, instantAt(line.value, offset, box.width))
  let index = -1
  bars.value.forEach((bar, candidate) => {
    if (Math.abs(bar.center - x) <= REACH && (index < 0 || Math.abs(bar.center - x) < Math.abs(bars.value[index].center - x)))
      index = candidate
  })
  hovered.value = index < 0 ? null : { index, ...tooltipAt(event.clientX, box.bottom) }
}

const summary = computed(() => {
  const pushes = props.worker.pushes
  if (pushes.length === 0) return 'No push in the last 6 hours'
  const unhealthy = pushes.filter(push => pushTone(push) !== 'good').length
  return `${pushes.length} push${pushes.length === 1 ? '' : 'es'} in the last 6 hours${unhealthy > 0 ? `, ${unhealthy} with skipped series` : ''}`
})
</script>

<template>
  <div class="push-bars" :class="{ large }">
    <span v-if="large" class="push-bars-max">{{ maxSeries }} series</span>
    <svg
      :viewBox="`0 0 ${WIDTH} ${height}`" preserveAspectRatio="none" :height="height" role="img" :aria-label="summary"
      @mousemove="hover" @mouseleave="hovered = null"
    >
      <rect class="hit" x="0" y="0" :width="WIDTH" :height="height" />
      <template v-if="large">
        <line v-for="tick in hourTicks(line)" :key="tick.at" class="grid" :x1="tick.x" :x2="tick.x" y1="0" :y2="height" />
      </template>
      <line class="baseline" x1="0" :x2="WIDTH" :y1="height - 0.5" :y2="height - 0.5" />
      <rect
        v-for="(bar, index) in bars" :key="bar.push.at" class="bar" :class="[bar.tone, { active: hovered?.index === index }]"
        :x="bar.x" :y="bar.y" :width="barWidth" :height="bar.height"
      />
    </svg>
    <div v-if="large" class="history-axis">
      <span v-for="tick in hourTicks(line)" :key="tick.at" :style="{ left: `${(tick.x / WIDTH) * 100}%` }">{{ tick.label }}</span>
    </div>
    <div v-if="active && hovered" class="history-tooltip" role="tooltip" :style="{ left: `${hovered.left}px`, top: `${hovered.top}px` }">
      <strong>{{ asUserDate(active.push.at) }}</strong>
      <span>{{ active.series }} series</span>
      <span>{{ active.push.saved }} saved<template v-if="active.push.skipped > 0">, <span class="worker-warning">{{ active.push.skipped }} skipped</span></template></span>
    </div>
  </div>
</template>

<style scoped>
.push-bars { position: relative; width: 160px; }
.push-bars.large { width: 100%; padding-bottom: 16px; }
.push-bars svg { display: block; width: 100%; cursor: crosshair; }
.push-bars-max { display: block; font-size: 10px; color: var(--text-dim); margin-bottom: 2px; }
.hit { fill: transparent; }
.grid { stroke: var(--border); stroke-width: 1; stroke-dasharray: 2 3; vector-effect: non-scaling-stroke; }
.baseline { stroke: var(--border); stroke-width: 1; vector-effect: non-scaling-stroke; }
.bar { opacity: 0.85; }
.bar.active { opacity: 1; stroke: var(--text); stroke-width: 1; vector-effect: non-scaling-stroke; }
.bar.good { fill: var(--accent-green); }
.bar.warn { fill: var(--accent-yellow); }
.bar.bad { fill: var(--accent-orange); }
.worker-warning { color: var(--accent-orange); }
</style>
