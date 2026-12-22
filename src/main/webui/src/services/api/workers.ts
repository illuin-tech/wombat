import type { WorkerStatus } from '@/domain/worker'
import { request } from '@/services/api/client'

export type { WorkerStatus } from '@/domain/worker'

/** The workers which called this aggregator since it started, by id. */
export function fetchWorkers(): Promise<WorkerStatus[]> {
  return request<WorkerStatus[]>('/api/workers', { messages: { 403: 'You are not allowed to see the workers.' } })
}
