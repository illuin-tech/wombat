import { computed, type Ref, type WritableComputedRef } from 'vue'
import { useRoute, useRouter, type LocationQueryRaw, type LocationQueryValue, type Router } from 'vue-router'

/** The page sizes a listing offers, and the one it starts with. */
export const LIST_PAGE_SIZES = [10, 25, 50, 100] as const
export const LIST_PAGE_SIZE = 25

/** The rows a page shows, as `1–50 of 720`. */
export function pageText(offset: number, shown: number, total: number): string {
  return total === 0 ? '' : `${offset + 1}–${offset + shown} of ${total.toLocaleString('en-US')}`
}

/**
 * A page of rows already loaded, kept in the URL's `offset` and `size` so it can be shared.
 * A new size goes back to the first page; an offset past the rows shows the last page.
 */
export function usePage<T>(rows: Ref<readonly T[]>) {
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
    get: () => {
      const last = Math.max(0, Math.ceil(rows.value.length / size.value) - 1) * size.value
      return Math.min(Math.max(0, Number(first(route.query.offset)) || 0), last)
    },
    set: value => replaceQuery({ offset: value || null }),
  })
  const page = computed(() => rows.value.slice(offset.value, offset.value + size.value))
  return { offset, page, size }
}

/** A listing's text filter, kept in the URL's `name`; a new one goes back to the first page. */
export function useFilter(name: string): WritableComputedRef<string> {
  const replaceQuery = useReplaceQuery()
  const route = useRoute()
  return computed({
    get: () => first(route.query[name]) ?? '',
    set: value => replaceQuery({ [name]: value || null, offset: null }),
  })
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
