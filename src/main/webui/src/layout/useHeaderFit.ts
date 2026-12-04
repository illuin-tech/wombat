import { onBeforeUnmount, onMounted, type Ref } from 'vue'

/**
 * What the header gives up, in order, while its content overflows its width. The dashboard's date range goes first:
 * the header then holds the same items on every page, and goes through the next steps at the same widths.
 */
const STEPS = ['no-range', 'no-tagline', 'collapsed', 'no-name'] as const

/** Sets the header's fitting classes, one per step it had to take. */
export function fitHeader(header: HTMLElement): void {
  header.classList.remove(...STEPS)
  for (const step of STEPS)
    if (header.scrollWidth > header.clientWidth)
      header.classList.add(step)
}

/** Refits the header on resize, and when its content changes (permissions, user, date range). */
export function useHeaderFit(header: Ref<HTMLElement | null>): void {
  const fit = (): void => {
    if (header.value)
      fitHeader(header.value)
  }
  const observer = new MutationObserver(fit)

  onMounted(() => {
    fit()
    observer.observe(header.value!, { childList: true, subtree: true, characterData: true })
    window.addEventListener('resize', fit)
    /* Web fonts change the text widths once loaded */
    void document.fonts?.ready.then(fit)
  })
  onBeforeUnmount(() => {
    observer.disconnect()
    window.removeEventListener('resize', fit)
  })
}
