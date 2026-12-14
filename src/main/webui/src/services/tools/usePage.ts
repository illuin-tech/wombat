import { computed, watch, type Ref, type WatchSource } from 'vue'
import { useRoute, useRouter, type LocationQueryRaw, type LocationQueryValue } from 'vue-router'

/** The page sizes a listing offers, and the one it starts with. */
export const LIST_PAGE_SIZES = [10, 25, 50, 100] as const
export const LIST_PAGE_SIZE = 25

/** The rows a page shows, as `1–50 of 720`. */
export function pageText(offset: number, shown: number, total: number): string {
  return total === 0 ? '' : `${offset + 1}–${offset + shown} of ${total.toLocaleString('en-US')}`
}

/**
 * A page of rows already loaded, kept in the URL's `offset` and `size` so it can be shared.
 * Back to the first page when `filters` or the page size change; an offset past the rows shows the last page.
 */
export function usePage<T>(rows: Ref<readonly T[]>, filters: WatchSource) {
  const route = useRoute()
  const router = useRouter()
  const size = computed({
    get: () => {
      const picked = Number(first(route.query.size))
      return (LIST_PAGE_SIZES as readonly number[]).includes(picked) ? picked : LIST_PAGE_SIZE
    },
    set: value => navigate({ size: value === LIST_PAGE_SIZE ? null : value, offset: null }),
  })
  const offset = computed({
    get: () => {
      const last = Math.max(0, Math.ceil(rows.value.length / size.value) - 1) * size.value
      return Math.min(Math.max(0, Number(first(route.query.offset)) || 0), last)
    },
    set: value => navigate({ offset: value || null }),
  })
  const page = computed(() => rows.value.slice(offset.value, offset.value + size.value))
  watch(filters, () => { offset.value = 0 })

  function navigate(changes: LocationQueryRaw): void {
    const next: LocationQueryRaw = { ...route.query, ...changes }
    for (const key of Object.keys(next)) if (next[key] === null) delete next[key]
    void router.replace({ query: next })
  }

  return { offset, page, size }
}

function first(value: LocationQueryValue | LocationQueryValue[] | undefined): string | null | undefined {
  return Array.isArray(value) ? value[0] : value
}
