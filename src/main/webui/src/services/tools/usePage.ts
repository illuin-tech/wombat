import { computed, ref, watch, type Ref, type WatchSource, type WritableComputedRef } from 'vue'
import { useRoute, useRouter, type LocationQueryRaw, type LocationQueryValue, type Router } from 'vue-router'
import type { Paged } from '@/services/api/client'
import { useAsync } from '@/services/tools/useAsync'

/** The page sizes a listing offers, and the one it starts with. */
export const LIST_PAGE_SIZES = [10, 25, 50, 100] as const
export const LIST_PAGE_SIZE = 25
/** How long a text filter waits for the typing to stop before it applies. */
export const FILTER_DELAY_MS = 200

/** The rows a page shows, as `1–50 of 720`. */
export function pageText(offset: number, shown: number, total: number): string {
  return total === 0 ? '' : `${offset + 1}–${offset + shown} of ${total.toLocaleString('en-US')}`
}

/** The rows a listing asks the API for. */
export interface ListSlice {
  offset: number
  limit: number
}

/**
 * A listing the API serves a page at a time, the page and its size kept in the URL's `offset` and `size` so it can be
 * shared. It loads again when they or `filters` change; a new size goes back to the first page, and an offset past the
 * rows to the last one.
 */
export function usePagedListing<T>(load: (slice: ListSlice) => Promise<Paged<T>>, filters: WatchSource) {
  const replaceQuery = useReplaceQuery()
  const route = useRoute()
  const size = computed({
    get: () => {
      const picked = Number(first(route.query.size))
      return (LIST_PAGE_SIZES as readonly number[]).includes(picked) ? picked : LIST_PAGE_SIZE
    },
    set: value => replaceQuery({ size: value === LIST_PAGE_SIZE ? null : value, offset: null }),
  })
  const offset = computed({
    get: () => Math.max(0, Number(first(route.query.offset)) || 0),
    set: value => replaceQuery({ offset: value || null }),
  })
  const listing = useAsync(load)
  const reload = () => listing.run({ offset: offset.value, limit: size.value })
  watch([offset, size, filters], reload, { immediate: true })
  watch(listing.data, page => {
    if (page && page.rows.length === 0 && offset.value > 0)
      offset.value = Math.max(0, Math.ceil(page.total / size.value) - 1) * size.value
  })
  return { listing, offset, size, reload }
}

/**
 * A listing's text filter, kept in the URL's `name`: `input` follows the typing, `value` the URL, written once the typing
 * stops. A new one goes back to the first page.
 */
export function useFilter(name: string): { input: Ref<string>; value: Ref<string> } {
  const replaceQuery = useReplaceQuery()
  const route = useRoute()
  const value = computed(() => first(route.query[name]) ?? '')
  const input = ref(value.value)
  let timer: ReturnType<typeof setTimeout> | undefined
  /* A URL changed elsewhere, e.g. going back, shows in the input unless typing is under way */
  watch(value, applied => {
    if (timer === undefined)
      input.value = applied
  })
  watch(input, typed => {
    clearTimeout(timer)
    timer = undefined
    if (typed === value.value)
      return
    timer = setTimeout(() => {
      timer = undefined
      replaceQuery({ [name]: typed || null, offset: null })
    }, FILTER_DELAY_MS)
  })
  return { input, value }
}

/** A listing's filter on some of `values`, kept in the URL's `name`, repeated; unknown values are left out. */
export function useFilters<T extends string>(name: string, values: readonly T[]): WritableComputedRef<T[]> {
  const replaceQuery = useReplaceQuery()
  const route = useRoute()
  return computed({
    get: () => [route.query[name] ?? []].flat().filter((value): value is T => values.includes(value as T)),
    set: picked => replaceQuery({ [name]: picked.length === 0 ? null : picked, offset: null }),
  })
}

/* The query of a navigation not done yet: changes made meanwhile build on it rather than on the stale route */
const pendingQueries = new WeakMap<Router, LocationQueryRaw>()

/** Replaces the URL's query with these changes, a `null` removing the parameter. */
function useReplaceQuery(): (changes: LocationQueryRaw) => void {
  const route = useRoute()
  const router = useRouter()
  return changes => {
    const next: LocationQueryRaw = { ...(pendingQueries.get(router) ?? route.query), ...changes }
    for (const key of Object.keys(next)) if (next[key] === null) delete next[key]
    pendingQueries.set(router, next)
    void router.replace({ query: next }).finally(() => {
      if (pendingQueries.get(router) === next)
        pendingQueries.delete(router)
    })
  }
}

function first(value: LocationQueryValue | LocationQueryValue[] | undefined): string | null | undefined {
  return Array.isArray(value) ? value[0] : value
}
