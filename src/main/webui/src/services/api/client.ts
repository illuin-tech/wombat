import { currentWorkspace, workspaceUrl } from '@/services/tools/workspace'

/** Status returned by Quarkus OIDC instead of an IdP redirect when an XHR hits an expired session. */
export const SESSION_EXPIRED_STATUS = 499

export type StatusMessages = Partial<Record<number, string>>

export interface ApiResponse<T> {
  status: { message: string } & Record<string, unknown>
  payload: T
}

export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
    readonly reason: string | null = null,
    /** The server's own explanation, e.g. which property is invalid, when it gives one. */
    readonly serverMessage: string | null = null,
    /** The `status.metadata` of the response, empty when it has none. */
    readonly metadata: Record<string, unknown> = {},
  ) {
    super(message)
    this.name = 'ApiError'
  }
}

interface ErrorDetails {
  reason: string | null
  serverMessage: string | null
  metadata: Record<string, unknown>
}

/** The `status.metadata` of a response envelope, empty when it has none. */
export function statusMetadata(status: unknown): Record<string, unknown> {
  const metadata = status && typeof status === 'object' && 'metadata' in status ? status.metadata : null
  return metadata && typeof metadata === 'object' && !Array.isArray(metadata) ? metadata as Record<string, unknown> : {}
}

async function errorDetails(response: Response): Promise<ErrorDetails> {
  try {
    const json = (await response.json()) as Partial<ApiResponse<unknown>>
    const metadata = statusMetadata(json.status)
    const reason = typeof metadata.reason === 'string' ? metadata.reason : null
    const serverMessage = typeof json.status?.message === 'string' && json.status.message ? json.status.message : null
    return { reason, serverMessage, metadata }
  } catch {
    return { reason: null, serverMessage: null, metadata: {} }
  }
}

const DEFAULT_MESSAGES: StatusMessages = {
  401: 'Your session has expired, reload the page to sign in again.',
}

export function errorMessage(status: number, messages: StatusMessages = {}): string {
  return messages[status] ?? DEFAULT_MESSAGES[status] ?? `Unexpected error (${status}), try again.`
}

export interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'DELETE'
  body?: unknown
  messages?: StatusMessages
  /** The workspace an endpoint of {@link WORKSPACE_ENDPOINTS} acts in, `null` for the default one: the current one when absent. */
  workspace?: string | null
}

/** The endpoints acting in the workspace their `workspace` parameter names, the default one when absent. */
const WORKSPACE_ENDPOINTS = ['/api/environments', '/api/assets', '/api/simulation/sandbox', '/api/impact', '/api/workspaces/move']

function inWorkspace(url: string, workspace: string | null | undefined): string {
  const path = url.split('?')[0]
  if (!WORKSPACE_ENDPOINTS.some(endpoint => path === endpoint || path.startsWith(`${endpoint}/`)))
    return url
  return workspaceUrl(url, workspace === undefined ? currentWorkspace.value : workspace)
}

export async function request<T>(url: string, options: RequestOptions = {}): Promise<T> {
  return (await requestResponse<T>(url, options)).payload
}

/** As {@link request}, but resolves to the whole envelope, for the callers reading its `status.metadata`. */
export async function requestResponse<T>(url: string, options: RequestOptions = {}): Promise<ApiResponse<T>> {
  const headers: Record<string, string> = {
    Accept: 'application/json',
    'X-Requested-With': 'JavaScript',
  }
  if (options.body !== undefined)
    headers['Content-Type'] = 'application/json'

  const response = await fetch(inWorkspace(url, options.workspace), {
    method: options.method ?? 'GET',
    headers,
    credentials: 'same-origin',
    body: options.body === undefined ? undefined : JSON.stringify(options.body),
  })

  if (response.status === SESSION_EXPIRED_STATUS) {
    window.location.reload()
    throw new ApiError(response.status, errorMessage(401, options.messages))
  }
  if (!response.ok) {
    const { reason, serverMessage, metadata } = await errorDetails(response)
    throw new ApiError(response.status, errorMessage(response.status, options.messages), reason, serverMessage, metadata)
  }

  if (response.status === 204)
    return { status: { message: '' }, payload: undefined as T }
  return (await response.json()) as ApiResponse<T>
}

/** A page of a listing, with how many rows match its filters. */
export interface Paged<T> {
  rows: T[]
  total: number
}

export type ListQuery = Record<string, string | number | boolean | readonly string[] | null | undefined>

/** Requests a page of a listing: `query` leaves out empty and false values, and repeats arrays. */
export async function requestPage<T>(url: string, query: ListQuery, options: RequestOptions = {}): Promise<Paged<T>> {
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(query))
    for (const item of Array.isArray(value) ? value : [value])
      if (item !== null && item !== undefined && item !== '' && item !== false)
        params.append(key, String(item))
  const response = await requestResponse<T[]>(params.size > 0 ? `${url}${url.includes('?') ? '&' : '?'}${params}` : url, options)
  const total = statusMetadata(response.status).total
  return { rows: response.payload, total: typeof total === 'number' ? total : response.payload.length }
}

/** What to tell the user about a failed call: the server's explanation of a refused request, otherwise the module's message. */
export function errorText(error: unknown): string {
  if (error instanceof ApiError)
    return (error.status === 400 || error.status === 409) && error.serverMessage ? error.serverMessage : error.message
  return error instanceof Error ? error.message : String(error)
}
