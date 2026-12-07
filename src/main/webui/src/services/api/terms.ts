import type { Equivalents, GlossaryKey, TermEntry, TermPage, VocabularyState } from '@/domain/term'
import { request } from '@/services/api/client'

/** A page of the terms of a format the modules know containing `query`, by key: those starting with it first. */
export function searchTerms(format: string, query: string, limit = 50): Promise<TermPage> {
  const params = new URLSearchParams({ format, q: query, limit: String(limit) })
  return request<TermPage>(`/api/terms?${params}`, {
    messages: { 400: 'Unknown term format.', 403: 'You are not allowed to read the modules.' },
  })
}

/** What a page of the Encyclopaedia asks: a format and a vocabulary narrow it, none meaning any. */
export interface TermBrowse {
  format?: string | null
  vocabulary?: string | null
  query?: string
  /** `key` (the default), `name`, `vocabulary` or `metadata.<key>`. */
  sort?: string | null
  descending?: boolean
  offset?: number
  limit?: number
}

/** A page of the terms the modules know, by key: those starting with the query first. */
export function browseTerms({ format, vocabulary, query, sort, descending, offset = 0, limit = 50 }: TermBrowse): Promise<TermPage> {
  const params = new URLSearchParams({ offset: String(offset), limit: String(limit) })
  if (format) params.set('format', format)
  if (vocabulary) params.set('vocabulary', vocabulary)
  if (query) params.set('q', query)
  if (sort) params.set('sort', sort)
  if (descending) params.set('order', 'desc')
  return request<TermPage>(`/api/terms?${params}`, {
    messages: { 400: 'Unknown term format or vocabulary.', 403: 'You are not allowed to read the modules.' },
  })
}

/** The term `term` of a format, with what its vocabulary says about it. */
export function fetchTermEntry(format: string, term: string): Promise<TermEntry> {
  const params = new URLSearchParams({ format, term })
  return request<TermEntry>(`/api/terms/entry?${params}`, {
    messages: { 400: 'Unknown term format.', 403: 'You are not allowed to read the modules.', 404: 'No module lists this term.' },
  })
}

/** What names the same model or thing as `term`, and its variants one link away: the term itself first. */
export function fetchEquivalents(format: string, term: string): Promise<Equivalents> {
  const params = new URLSearchParams({ format, term })
  return request<Equivalents>(`/api/terms/equivalents?${params}`, {
    messages: { 400: 'Unknown term format.', 403: 'You are not allowed to read the modules.', 404: 'No module lists this term.' },
  })
}

/** The vocabularies the modules declare, those listing the most terms first. */
export function fetchVocabularies(): Promise<VocabularyState[]> {
  return request<VocabularyState[]>('/api/terms/vocabularies', {
    messages: { 403: 'You are not allowed to read the modules.' },
  })
}

/** The metadata keys the glossary defines, by format, with what each means. */
export function fetchGlossary(): Promise<GlossaryKey[]> {
  return request<GlossaryKey[]>('/api/terms/glossary', {
    messages: { 403: 'You are not allowed to read the modules.' },
  })
}
