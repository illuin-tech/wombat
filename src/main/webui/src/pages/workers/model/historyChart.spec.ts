import { describe, expect, it } from 'vitest'
import { tooltipAt } from './historyChart'

describe('tooltipAt', () => {
  it('goes under the chart, beside the pointer', () => {
    expect(tooltipAt(100, { top: 50, bottom: 80 })).toEqual({ left: '114px', top: '86px', width: '260px' })
  })

  it('stays in the window: left of its edge, and above a chart at its bottom', () => {
    const bottom = window.innerHeight - 10
    const placed = tooltipAt(window.innerWidth, { top: bottom - 30, bottom })

    expect(placed.left).toBe(`${window.innerWidth - 268}px`)
    expect(Number.parseInt(placed.top)).toBeLessThan(bottom - 30)
  })
})
