import { describe, expect, it } from 'vitest'
import { defineComponent, ref } from 'vue'
import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import { pageText, usePage } from './usePage'

describe('pageText', () => {
  it('says which rows are shown of how many', () => {
    expect(pageText(50, 50, 2331)).toBe('51–100 of 2,331')
    expect(pageText(0, 0, 0)).toBe('')
  })
})

describe('page', () => {
  /* 30 rows, filtered by `filter` */
  async function setup(url: string) {
    const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/list', component: { template: '<div />' } }] })
    await router.push(url)
    const filter = ref('')
    let paged!: ReturnType<typeof usePage<number>>
    mount(defineComponent({ setup: () => { paged = usePage(ref(Array.from({ length: 30 }, (_, index) => index)), filter); return () => null } }), { global: { plugins: [router] } })
    return { router, filter, ...paged }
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

  it('goes back to the first page under a new filter', async () => {
    const { router, filter } = await setup('/list?offset=25&size=10')
    filter.value = 'something'
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({ size: '10' })
  })
})
