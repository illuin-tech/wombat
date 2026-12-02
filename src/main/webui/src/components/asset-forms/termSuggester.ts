import type { InjectionKey } from 'vue'
import type { TermEntry } from '@/domain/term'

/** Finds the known terms of a format matching what was typed; provided by the page, so that the form does not depend on the API. */
export type TermSuggester = (format: string, query: string) => Promise<TermEntry[]>

export const TERM_SUGGESTER_KEY: InjectionKey<TermSuggester> = Symbol('termSuggester')
