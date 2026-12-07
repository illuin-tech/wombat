import { describe, expect, it } from 'vitest'
import type { AssetConfigChange, AssetProfilePeriod } from '@/services/api/environments'
import { configChangeEntries, orderProfilePeriods, profileClassName, profileSummary } from './assetHistory'

function period(id: number, kind: AssetProfilePeriod['kind'], validFrom: string, declaredId: number | null = null): AssetProfilePeriod {
  return { id, assetId: 'cluster', assetType: 't', kind, profile: {}, profileClass: null, declaredId, validFrom, validTo: null }
}

function change(action: AssetConfigChange['action'], changedAt: string, snapshot: Record<string, unknown>): AssetConfigChange {
  return { action, changedAt, snapshot }
}

describe('orderProfilePeriods', () => {
  it('puts each declared period, newest first, before the periods inferred from it, newest first', () => {
    const ordered = orderProfilePeriods([
      period(1, 'DECLARED', '2026-01-01'),
      period(2, 'INFERRED', '2026-01-02', 1),
      period(3, 'INFERRED', '2026-01-03', 1),
      period(4, 'DECLARED', '2026-02-01'),
      period(5, 'INFERRED', '2026-02-02', 4),
      period(6, 'INFERRED', '2026-01-04', 99),
    ])

    expect(ordered.map(p => p.id)).toEqual([4, 5, 1, 3, 2, 6])
  })
})

describe('configChangeEntries', () => {
  it('lists the changes newest first, with the fields each one changed', () => {
    const entries = configChangeEntries([
      change('CREATE', '2026-01-01', { id: 'a', name: 'A', type: 't', data: { namespaces: ['x'], profile: { location: 'FRA' } } }),
      change('UPDATE', '2026-01-02', { id: 'a', name: 'A', type: 't', disabled: false, data: { namespaces: ['x', 'y'], profile: { location: 'FRA' } } }),
      change('UPDATE', '2026-01-03', { id: 'a', name: 'B', type: 't', disabled: true, data: { namespaces: ['x', 'y'], profile: { location: 'USA' } } }),
    ])

    expect(entries.map(entry => entry.fields)).toEqual([
      [
        { path: 'disabled', before: 'false', after: 'true' },
        { path: 'name', before: 'A', after: 'B' },
        { path: 'profile.location', before: 'FRA', after: 'USA' },
      ],
      [{ path: 'namespaces[1]', before: null, after: 'y' }],
      [],
    ])
  })

  it('tells a re-creation from a creation, and shows no fields for a deletion', () => {
    const entries = configChangeEntries([
      change('CREATE', '2026-01-01', { id: 'a', name: 'A' }),
      change('DELETE', '2026-01-02', { id: 'a', name: 'A' }),
      change('CREATE', '2026-01-03', { id: 'a', name: 'B' }),
    ])

    expect(entries.map(entry => [entry.action, entry.recreated, entry.fields.length])).toEqual([
      ['CREATE', true, 1],
      ['DELETE', false, 0],
      ['CREATE', false, 0],
    ])
  })
})

describe('profileSummary', () => {
  it('shows scalar properties and counts nested ones', () => {
    expect(profileSummary({ instanceType: 'c5a.4xlarge', location: 'FRA', models: [{}, {}], cpu: { cores: 4 } }))
      .toBe('instanceType: c5a.4xlarge, location: FRA, models: [2], cpu: {…}')
  })

  it('cuts a long summary', () => {
    expect(profileSummary({ key: 'x'.repeat(200) })).toHaveLength(90)
  })
})

describe('profileClassName', () => {
  it('keeps the simple name', () => {
    expect(profileClassName('tech.illuin.wombat.module.KubernetesAPIInferredProfile')).toBe('KubernetesAPIInferredProfile')
    expect(profileClassName(null)).toBeNull()
  })
})
