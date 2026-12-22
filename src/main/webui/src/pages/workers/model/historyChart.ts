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

/** Half the widest tooltip, to keep it on screen. */
const TOOLTIP_HALF_WIDTH = 140

/**
 * Where the tooltip of a chart goes, in viewport pixels: under the chart, centered on the pointer, kept on screen. It is
 * placed in the viewport, so that it never overflows (and scrolls) the table the chart is in.
 */
export function tooltipAt(clientX: number, chartBottom: number): { left: number; top: number } {
  const viewport = typeof window === 'undefined' ? 0 : window.innerWidth
  const left = viewport > 2 * TOOLTIP_HALF_WIDTH ? Math.min(Math.max(clientX, TOOLTIP_HALF_WIDTH), viewport - TOOLTIP_HALF_WIDTH) : clientX
  return { left, top: chartBottom + 6 }
}
