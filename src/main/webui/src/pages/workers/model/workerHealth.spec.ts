import { describe, expect, it } from 'vitest'
import type { WorkerHealth, WorkerStatus } from '@/domain/worker'
import { formatEvery, healthCounts, healthSegments, pushTone, moduleName, modulesMissingHere, stalledAssets, versionDiffers } from './workerHealth'

function worker(id: string, health: WorkerHealth): WorkerStatus {
  return { id, health, lastContactAt: '2026-01-01T00:00:00Z', info: null, declaration: null, declarationError: null, push: null, pushes: [], healthHistory: [] }
}

describe('healthCounts', () => {
  it('counts the workers of each health, worst first, leaving out those none has', () => {
    expect(healthCounts([worker('a', 'HEALTHY'), worker('b', 'SILENT'), worker('c', 'HEALTHY')])).toEqual([
      { health: 'SILENT', count: 1 },
      { health: 'HEALTHY', count: 2 },
    ])
    expect(healthCounts([])).toEqual([])
  })
})

describe('worker info helpers', () => {
  const info = { at: '', version: '1.0.0', instance: 'i', startedAt: '', heartbeat: '10s', environmentsFile: null, environmentsApi: false, sampling: [] }

  it('lists the modules active on the worker but not on the aggregator', () => {
    const status = { ...worker('a', 'HEALTHY'), info: { ...info, modules: [
      { type: 'x.on', active: true, activeHere: true },
      { type: 'x.missing', active: true, activeHere: false },
      { type: 'x.off', active: false, activeHere: false },
    ] } }
    expect(modulesMissingHere(status)).toEqual(['x.missing'])
    expect(modulesMissingHere(worker('b', 'HEALTHY'))).toEqual([])
  })

  it('tells a version other than the aggregator\'s, only when both are known', () => {
    const status = { ...worker('a', 'HEALTHY'), info: { ...info, modules: [] } }
    expect(versionDiffers(status, '1.0.0')).toBe(false)
    expect(versionDiffers(status, '1.1.0')).toBe(true)
    expect(versionDiffers(status, null)).toBe(false)
    expect(versionDiffers(worker('b', 'HEALTHY'), '1.1.0')).toBe(false)
  })

  it('names a module by the last part of its type', () => {
    expect(moduleName('tech.illuin.wombat-module.kubernetes-api')).toBe('kubernetes-api')
    expect(moduleName('plain')).toBe('plain')
  })
})

describe('sampling helpers', () => {
  it('lists the stalled assets of a worker', () => {
    const asset = { environment: 'e', asset: 'a', type: 't', every: 10, lastAt: null, lastMetrics: null, stalled: false }
    const status: WorkerStatus = {
      ...worker('a', 'FAILING'),
      info: { at: '', version: '1', instance: 'i', startedAt: '', heartbeat: '10s', environmentsFile: null, environmentsApi: false, modules: [], sampling: [asset, { ...asset, asset: 'b', stalled: true }] },
    }
    expect(stalledAssets(status).map(entry => entry.asset)).toEqual(['b'])
    expect(stalledAssets(worker('b', 'HEALTHY'))).toEqual([])
  })

  it('formats a sampling interval', () => {
    expect(formatEvery(10)).toBe('10s')
    expect(formatEvery(300)).toBe('5min')
    expect(formatEvery(5430)).toBe('1h 30min 30s')
    expect(formatEvery(3600)).toBe('1h')
  })
})

describe('history helpers', () => {
  it('clips the health to the window, each change holding until the next', () => {
    const now = Date.parse('2026-01-01T12:00:00Z')
    const status: WorkerStatus = { ...worker('a', 'HEALTHY'), healthHistory: [
      { since: '2025-12-31T00:00:00Z', health: 'FAILING' },
      { since: '2026-01-01T03:00:00Z', health: 'LATE' },
      { since: '2026-01-01T11:00:00Z', health: 'HEALTHY' },
    ] }

    expect(healthSegments(status, now)).toEqual([
      { start: Date.parse('2026-01-01T06:00:00Z'), end: Date.parse('2026-01-01T11:00:00Z'), health: 'LATE' },
      { start: Date.parse('2026-01-01T11:00:00Z'), end: now, health: 'HEALTHY' },
    ])
  })

  it('tones a push by its skipped series', () => {
    expect(pushTone({ at: '', saved: 3, skipped: 0 })).toBe('good')
    expect(pushTone({ at: '', saved: 3, skipped: 1 })).toBe('warn')
    expect(pushTone({ at: '', saved: 0, skipped: 1 })).toBe('bad')
    expect(pushTone({ at: '', saved: 0, skipped: 0 })).toBe('good')
  })
})
