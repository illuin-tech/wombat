import { computed, ref, watch, type Ref } from 'vue'

/** The page sizes a listing offers, and the one it starts with. */
export const LIST_PAGE_SIZES = [10, 25, 50, 100] as const
export const LIST_PAGE_SIZE = 25

/** The rows a page shows, as `1–50 of 720`. */
export function pageText(offset: number, shown: number, total: number): string {
  return total === 0 ? '' : `${offset + 1}–${offset + shown} of ${total.toLocaleString('en-US')}`
}

/** A page of rows already loaded, back to the first one whenever the rows or the page size change, e.g. under a new filter. */
export function usePage<T>(rows: Ref<readonly T[]>, initialSize = LIST_PAGE_SIZE) {
  const offset = ref(0)
  const size = ref(initialSize)
  watch([rows, size], () => { offset.value = 0 })
  const page = computed(() => rows.value.slice(offset.value, offset.value + size.value))
  return { offset, page, size }
}
