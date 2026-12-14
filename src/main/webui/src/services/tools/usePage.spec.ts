import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { effectScope, nextTick, ref, type EffectScope } from 'vue'
import { pageText, usePage } from './usePage'

describe('pageText', () => {
  it('says which rows are shown of how many', () => {
    expect(pageText(50, 50, 2331)).toBe('51–100 of 2,331')
    expect(pageText(0, 0, 0)).toBe('')
  })
})

describe('page', () => {
  let scope: EffectScope

  beforeEach(() => { scope = effectScope() })
  afterEach(() => scope.stop())

  it('shows the rows of the current page', () => {
    const rows = ref([1, 2, 3, 4, 5])
    const { offset, page } = scope.run(() => usePage(rows, 2))!
    expect(page.value).toEqual([1, 2])
    offset.value = 4
    expect(page.value).toEqual([5])
  })

  it('goes back to the first page when the rows change', async () => {
    const rows = ref([1, 2, 3, 4, 5])
    const { offset, page } = scope.run(() => usePage(rows, 2))!
    offset.value = 2
    rows.value = [4, 5]
    await nextTick()
    expect(offset.value).toBe(0)
    expect(page.value).toEqual([4, 5])
  })

  it('goes back to the first page when the page size changes', async () => {
    const rows = ref([1, 2, 3, 4, 5])
    const { offset, page, size } = scope.run(() => usePage(rows, 2))!
    offset.value = 2
    size.value = 3
    await nextTick()
    expect(offset.value).toBe(0)
    expect(page.value).toEqual([1, 2, 3])
  })
})
