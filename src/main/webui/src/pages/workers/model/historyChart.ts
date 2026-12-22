import { HISTORY_MS } from '@/pages/workers/model/workerHealth'

/** Geometry of a worker history chart: `width` units for the last {@link HISTORY_MS} until `now`. */
export interface Timeline {
  from: number
  now: number
  width: number
}

export function timeline(now: number, width: number): Timeline {
  return { from: now - HISTORY_MS, now, width }
}

/** The x of an instant, in chart units. */
export function xOf(line: Timeline, at: number): number {
  return ((at - line.from) / HISTORY_MS) * line.width
}

/**
 * The instant under the pointer, from its offset in the rendered chart: the chart is stretched to its box, so the
 * offset is scaled by the box width (the chart's own width when it has no layout, e.g. in tests).
 */
export function instantAt(line: Timeline, offsetX: number, boxWidth: number): number {
  const width = boxWidth > 0 ? boxWidth : line.width
  return line.from + (Math.min(Math.max(offsetX, 0), width) / width) * HISTORY_MS
}

/** The hours of the window, oldest first, to label the time axis of a large chart: `HH:mm` in UTC, at each full hour. */
export function hourTicks(line: Timeline): { at: number; x: number; label: string }[] {
  const ticks = []
  const first = Math.ceil(line.from / 3600_000) * 3600_000
  for (let at = first; at <= line.now; at += 3600_000) {
    const date = new Date(at)
    ticks.push({ at, x: xOf(line, at), label: `${String(date.getUTCHours()).padStart(2, '0')}:00` })
  }
  return ticks
}

/** The width of a chart's tooltip, a `floating-tip`. */
const TIP_WIDTH = 260
const TIP_HEIGHT = 130

/**
 * Where the tooltip of a chart goes, in the window: beside the pointer, under the chart or above it when there is no room
 * left below, and kept within the window.
 */
export function tooltipAt(clientX: number, chart: { top: number; bottom: number }): { left: string; top: string; width: string } {
  const left = Math.max(8, Math.min(clientX + 14, window.innerWidth - TIP_WIDTH - 8))
  const top = chart.bottom + 6 + TIP_HEIGHT > window.innerHeight ? Math.max(8, chart.top - TIP_HEIGHT) : chart.bottom + 6
  return { left: `${left}px`, top: `${top}px`, width: `${TIP_WIDTH}px` }
}
