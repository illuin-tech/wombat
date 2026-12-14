import type {
  AnchorGraph,
  Coverage,
  CoverageCategory,
  CoveredTerms,
  FlagCategory,
  Reconciliation,
  ReconciliationFlags,
  ReconciliationHistory,
  RuleTerms,
} from '@/domain/termReconciliation'
import { request } from '@/services/api/client'

const FORBIDDEN = 'You are not allowed to read the modules.'
const NO_RUN = 'No reconciliation has run yet.'

/** The latest reconciliation run: its figures, and the rules of each format with what each applied to. */
export function fetchReconciliation(): Promise<Reconciliation> {
  return request<Reconciliation>('/api/terms/reconciliation', { messages: { 403: FORBIDDEN, 404: NO_RUN } })
}

/** A page of the terms and anchors the rule `id` of a format applied to in the latest run. */
export function fetchRuleTerms(format: string, id: string, offset = 0, limit = 50): Promise<RuleTerms> {
  const params = new URLSearchParams({ offset: String(offset), limit: String(limit) })
  return request<RuleTerms>(`/api/terms/reconciliation/rules/${encodeURIComponent(format)}/${encodeURIComponent(id)}?${params}`, {
    messages: { 400: 'Unknown term format.', 403: FORBIDDEN, 404: 'The latest run has no such rule.' },
  })
}

/** The categories of what the rules of the latest run flagged for a format, the terms they left unlinked among them. */
export function fetchFlagCategories(format: string): Promise<FlagCategory[]> {
  return request<FlagCategory[]>(`/api/terms/reconciliation/flags/categories?${new URLSearchParams({ format })}`, {
    messages: { 400: 'Unknown term format.', 403: FORBIDDEN, 404: NO_RUN },
  })
}

/** A page of what the rules of the latest run flagged for a format in one category, in the order they did. */
export function fetchFlags(format: string, category: string, offset = 0, limit = 50): Promise<ReconciliationFlags> {
  const params = new URLSearchParams({ format, category, offset: String(offset), limit: String(limit) })
  return request<ReconciliationFlags>(`/api/terms/reconciliation/flags?${params}`, {
    messages: { 400: 'Unknown term format.', 403: FORBIDDEN, 404: NO_RUN },
  })
}

/** How the listed terms of each vocabulary of a format resolve. */
export function fetchCoverage(format: string): Promise<Coverage[]> {
  return request<Coverage[]>(`/api/terms/reconciliation/coverage?${new URLSearchParams({ format })}`, {
    messages: { 400: 'Unknown term format.', 403: FORBIDDEN },
  })
}

/** A page of the listed terms of a vocabulary a coverage figure counts. */
export function fetchCoveredTerms(format: string, vocabulary: string, category: CoverageCategory, offset = 0, limit = 50): Promise<CoveredTerms> {
  const params = new URLSearchParams({ format, vocabulary, category, offset: String(offset), limit: String(limit) })
  return request<CoveredTerms>(`/api/terms/reconciliation/coverage/terms?${params}`, {
    messages: { 400: 'Unknown term format, vocabulary or figure.', 403: FORBIDDEN },
  })
}

/** The graph of the top anchor a term belongs to. */
export function fetchAnchorGraph(format: string, term: string): Promise<AnchorGraph> {
  return request<AnchorGraph>(`/api/terms/reconciliation/graph?${new URLSearchParams({ format, term })}`, {
    messages: { 400: 'Unknown term format.', 403: FORBIDDEN, 404: 'This term does not match a wombat term.' },
  })
}

/** A page of the reconciliation runs, latest first. */
export function fetchReconciliationHistory(offset = 0, limit = 20): Promise<ReconciliationHistory> {
  const params = new URLSearchParams({ offset: String(offset), limit: String(limit) })
  return request<ReconciliationHistory>(`/api/terms/reconciliation/history?${params}`, { messages: { 403: FORBIDDEN } })
}
