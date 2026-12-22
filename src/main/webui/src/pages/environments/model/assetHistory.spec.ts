import { describe, expect, it } from 'vitest'
import type { AssetHistoryEntry, ResolvedProfileEntry } from '@/services/api/environments'
import { changeSummary, fieldText, resolvedSummary } from './assetHistory'

const entry = (action: AssetHistoryEntry['action'], paths: string[]): AssetHistoryEntry => ({
  action,
  changedAt: '2026-11-01T00:00:00Z',
  snapshot: { id: 'a', name: null, type: 't', data: {} },
  changes: paths.map(path => ({ path, before: null, after: null })),
})

describe('changeSummary', () => {
  it('tells the action and the paths of the fields it changed', () => {
    expect(changeSummary(entry('UPDATE', ['profile.location', 'settings.namespaces']))).toBe('Updated: profile.location, settings.namespaces')
    expect(changeSummary(entry('CREATE', []))).toBe('Created')
  })

  it('cuts a long summary', () => {
    expect(changeSummary(entry('UPDATE', ['x'.repeat(200)]))).toHaveLength(90)
  })
})

describe('resolvedSummary', () => {
  const origin = { name: 'NODES', label: 'Inferred from nodes', description: 'From the capacity of the nodes' }
  const resolved = (paths: string[] | null): ResolvedProfileEntry => ({
    validFrom: '2026-11-01T00:00:00Z',
    profile: { type: 'server' },
    origin,
    warnings: [],
    changes: paths === null ? null : paths.map(path => ({ path, before: null, after: null })),
  })

  it('tells the origin and the paths of what changed from the profile before', () => {
    expect(resolvedSummary(resolved(['profile.instanceType', 'origin.name']))).toBe('Inferred from nodes: profile.instanceType, origin.name')
    expect(resolvedSummary(resolved(null))).toBe('Inferred from nodes')
  })

  it('tells a gap follows an edit of the declared profile', () => {
    expect(resolvedSummary({ ...resolved(null), profile: null, origin: null })).toBe('Declared profile edited: nothing resolved from it yet')
  })
})

describe('fieldText', () => {
  it('shows a string as is, other values as JSON, and none as a dash', () => {
    expect(fieldText('FRA')).toBe('FRA')
    expect(fieldText(['a', 'b'])).toBe('["a","b"]')
    expect(fieldText(null)).toBe('—')
  })
})
