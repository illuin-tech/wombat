import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import type { WorkerStatus } from '@/domain/worker'
import { fetchWorkers } from '@/services/api/workers'
import WorkersPage from './WorkersPage.vue'

vi.mock('@/services/api/workers', () => ({ fetchWorkers: vi.fn() }))

const fetchWorkersMock = vi.mocked(fetchWorkers)
const EAST: WorkerStatus = {
  id: 'east', health: 'HEALTHY', lastContactAt: '2026-01-01T12:00:00Z', info: null, declaration: null, declarationError: null, push: null,
  pushes: [], healthHistory: [],
}
let wrapper: VueWrapper

beforeEach(() => { vi.useFakeTimers() })
afterEach(() => {
  wrapper.unmount()
  vi.useRealTimers()
})

async function mountPage(): Promise<void> {
  wrapper = mount(WorkersPage)
  await flushPromises()
}

async function nextRefresh(): Promise<void> {
  await vi.advanceTimersByTimeAsync(30_000)
  await flushPromises()
}

describe('WorkersPage', () => {
  it('keeps the last list when a refresh fails, next to the error', async () => {
    fetchWorkersMock.mockResolvedValueOnce([EAST]).mockRejectedValueOnce(new Error('Bad gateway')).mockResolvedValueOnce([])
    await mountPage()
    expect(wrapper.findAll('.worker-row')).toHaveLength(1)

    await nextRefresh()
    expect(wrapper.text()).toContain('Bad gateway')
    expect(wrapper.findAll('.worker-row')).toHaveLength(1)

    await nextRefresh()
    expect(wrapper.text()).not.toContain('Bad gateway')
    expect(wrapper.text()).toContain('No worker called this aggregator')
  })

  it('does not tell that no worker called when it could not load them', async () => {
    fetchWorkersMock.mockRejectedValueOnce(new Error('Bad gateway'))
    await mountPage()

    expect(wrapper.text()).toContain('Bad gateway')
    expect(wrapper.text()).not.toContain('No worker called this aggregator')
  })
})
