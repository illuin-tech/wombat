import { describe, expect, it } from 'vitest'
import { defineComponent, ref } from 'vue'
import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import { pageText, useFilter, useFilters, usePage } from './usePage'

describe('pageText', () => {
  it('says which rows are shown of how many', () => {
    expect(pageText(50, 50, 2331)).toBe('51–100 of 2,331')
    expect(pageText(0, 0, 0)).toBe('')
  })
})

describe('page', () => {
  /* 30 rows, with a text filter `q` and a filter on colours */
  async function setup(url: string) {
    const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/list', component: { template: '<div />' } }] })
    await router.push(url)
    let listing!: ReturnType<typeof usePage<number>> & { filter: ReturnType<typeof useFilter>; colours: ReturnType<typeof useFilters<'red' | 'blue'>> }
    mount(defineComponent({
      setup: () => {
        listing = { ...usePage(ref(Array.from({ length: 30 }, (_, index) => index))), filter: useFilter('q'), colours: useFilters('colour', ['red', 'blue'] as const) }
        return () => null
      },
    }), { global: { plugins: [router] } })
    return { router, ...listing }
  }

  it('starts on the first page of 25 rows', async () => {
    const { offset, size, page } = await setup('/list')
    expect([offset.value, size.value, page.value.length]).toEqual([0, 25, 25])
  })

  it('reads the page and its size from the URL', async () => {
    const { offset, size, page } = await setup('/list?offset=20&size=10')
    expect([offset.value, size.value]).toEqual([20, 10])
    expect(page.value).toEqual([20, 21, 22, 23, 24, 25, 26, 27, 28, 29])
  })

  it('shows the last page for an offset past the rows, and 25 rows for a size not offered', async () => {
    const { offset, size } = await setup('/list?offset=90&size=7')
    expect([offset.value, size.value]).toEqual([25, 25])
  })

  it('writes the page to the URL, leaving the defaults out', async () => {
    const { router, offset, size } = await setup('/list')
    offset.value = 25
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({ offset: '25' })

    size.value = 50
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({ size: '50' })

    size.value = 25
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({})
  })

  it('reads the filters from the URL, leaving unknown values out', async () => {
    const { filter, colours } = await setup('/list?q=lab&colour=red&colour=green')
    expect(filter.value).toBe('lab')
    expect(colours.value).toEqual(['red'])
  })

  it('writes the filters to the URL, going back to the first page', async () => {
    const { router, filter, colours } = await setup('/list?offset=25&size=10')
    filter.value = 'lab'
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({ size: '10', q: 'lab' })

    colours.value = ['red', 'blue']
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({ size: '10', q: 'lab', colour: ['red', 'blue'] })

    filter.value = ''
    colours.value = []
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({ size: '10' })
  })
})
