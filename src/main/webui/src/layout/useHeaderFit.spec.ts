import { describe, expect, it } from 'vitest'
import { fitHeader } from './useHeaderFit'

/* The width the header's content takes after each step */
const WIDTHS: Record<string, number> = { 'no-range': 800, 'no-tagline': 600, collapsed: 400, 'no-name': 300 }

function header(width: number): HTMLElement {
  const element = document.createElement('div')
  Object.defineProperty(element, 'clientWidth', { value: width, configurable: true })
  Object.defineProperty(element, 'scrollWidth', { get: () => WIDTHS[[...element.classList].at(-1) ?? ''] ?? 900 })
  return element
}

function fitted(width: number): string[] {
  const element = header(width)
  fitHeader(element)
  return [...element.classList]
}

describe('fitHeader', () => {
  it('keeps everything when the content fits', () => {
    expect(fitted(1000)).toEqual([])
  })

  it('drops the date range first', () => {
    expect(fitted(850)).toEqual(['no-range'])
  })

  it('then drops the tagline', () => {
    expect(fitted(700)).toEqual(['no-range', 'no-tagline'])
  })

  it('then collapses the nav', () => {
    expect(fitted(500)).toEqual(['no-range', 'no-tagline', 'collapsed'])
  })

  it('then drops the user name', () => {
    expect(fitted(350)).toEqual(['no-range', 'no-tagline', 'collapsed', 'no-name'])
  })

  it('expands back when the header widens', () => {
    const element = header(350)
    fitHeader(element)
    Object.defineProperty(element, 'clientWidth', { value: 1000, configurable: true })
    fitHeader(element)
    expect([...element.classList]).toEqual([])
  })
})
