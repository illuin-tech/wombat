import { computed, ref, watch, type Ref } from 'vue'

/** The rows a listing page shows at once. */
export const LIST_PAGE_SIZE = 25

/** The rows a page shows, as `1–50 of 720`. */
export function pageText(offset: number, shown: number, total: number): string {
  return total === 0 ? '' : `${offset + 1}–${offset + shown} of ${total.toLocaleString('en-US')}`
}

/** A page of rows already loaded, back to the first one whenever the rows change, e.g. under a new filter. */
export function usePage<T>(rows: Ref<readonly T[]>, size = LIST_PAGE_SIZE) {
  const offset = ref(0)
  watch(rows, () => { offset.value = 0 })
  const page = computed(() => rows.value.slice(offset.value, offset.value + size))
  return { offset, page, size }
}
