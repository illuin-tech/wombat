import type { TermEntry } from '@/domain/term'
import { request } from '@/services/api/client'

/** The terms of a format the modules know containing `query`: those whose key starts with it first. */
export function searchTerms(format: string, query: string, limit = 50): Promise<TermEntry[]> {
  const params = new URLSearchParams({ format, q: query, limit: String(limit) })
  return request<TermEntry[]>(`/api/terms?${params}`, {
    messages: { 400: 'Unknown term format.', 403: 'You are not allowed to read the modules.' },
  })
}
