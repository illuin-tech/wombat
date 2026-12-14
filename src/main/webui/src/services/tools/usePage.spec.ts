import { afterEach, describe, expect, it, vi } from 'vitest'
import { defineComponent } from 'vue'
import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import { FILTER_DELAY_MS, pageText, useFilter, useFilters, usePagedListing, type ListSlice } from './usePage'

describe('pageText', () => {
  it('says which rows are shown of how many', () => {
    expect(pageText(50, 50, 2331)).toBe('51–100 of 2,331')
    expect(pageText(0, 0, 0)).toBe('')
  })
})

describe('paged listing', () => {
  afterEach(() => vi.useRealTimers())

  /* A listing of 30 rows served by `load`, with a text filter `q` and a filter on colours */
  async function setup(url: string) {
    const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/list', component: { template: '<div />' } }] })
    await router.push(url)
    const load = vi.fn(async ({ offset, limit }: ListSlice) => ({ rows: Array.from({ length: 30 }, (_, index) => index).slice(offset, offset + limit), total: 30 }))
    let listing!: ReturnType<typeof usePagedListing<number>> & { filter: ReturnType<typeof useFilter>; colours: ReturnType<typeof useFilters<'red' | 'blue'>> }
    mount(defineComponent({
      setup: () => {
        const filter = useFilter('q')
        const colours = useFilters('colour', ['red', 'blue'] as const)
        listing = { ...usePagedListing(load, () => [filter.value.value, colours.value]), filter, colours }
        return () => null
      },
    }), { global: { plugins: [router] } })
    await flushPromises()
    return { router, load, ...listing }
  }

  it('loads the first page of 25 rows', async () => {
    const { load, listing } = await setup('/list')
    expect(load).toHaveBeenLastCalledWith({ offset: 0, limit: 25 })
    expect(listing.data.value?.rows).toHaveLength(25)
  })

  it('loads the page the URL names', async () => {
    const { load, offset, size } = await setup('/list?offset=20&size=10')
    expect([offset.value, size.value]).toEqual([20, 10])
    expect(load).toHaveBeenLastCalledWith({ offset: 20, limit: 10 })
  })

  it('loads 25 rows for a size not offered, and the last page for an offset past the rows', async () => {
    const { router, load } = await setup('/list?offset=90&size=7')
    expect(load).toHaveBeenLastCalledWith({ offset: 25, limit: 25 })
    expect(router.currentRoute.value.query).toEqual({ offset: '25', size: '7' })
  })

  it('writes the page to the URL, leaving the defaults out, and loads it', async () => {
    const { router, load, offset, size } = await setup('/list')
    offset.value = 25
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({ offset: '25' })
    expect(load).toHaveBeenLastCalledWith({ offset: 25, limit: 25 })

    size.value = 50
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({ size: '50' })
    expect(load).toHaveBeenLastCalledWith({ offset: 0, limit: 50 })

    size.value = 25
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({})
  })

  it('reads the filters from the URL, leaving unknown values out', async () => {
    const { filter, colours } = await setup('/list?q=lab&colour=red&colour=green')
    expect([filter.input.value, filter.value.value]).toEqual(['lab', 'lab'])
    expect(colours.value).toEqual(['red'])
  })

  it('writes the text filter once the typing stops, going back to the first page', async () => {
    vi.useFakeTimers()
    const { router, load, filter } = await setup('/list?offset=25&size=10')
    const loads = load.mock.calls.length
    filter.input.value = 'la'
    await flushPromises()
    filter.input.value = 'lab'
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({ offset: '25', size: '10' })

    vi.advanceTimersByTime(FILTER_DELAY_MS)
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({ size: '10', q: 'lab' })
    expect(load).toHaveBeenCalledTimes(loads + 1)
  })

  it('writes the other filters right away, going back to the first page', async () => {
    const { router, colours } = await setup('/list?offset=25&size=10')
    colours.value = ['red', 'blue']
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({ size: '10', colour: ['red', 'blue'] })

    colours.value = []
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({ size: '10' })
  })

  it('shows a filter changed elsewhere in the URL', async () => {
    const { router, filter } = await setup('/list?q=lab')
    await router.replace({ query: { q: 'prod' } })
    await flushPromises()
    expect(filter.input.value).toBe('prod')
  })
})
