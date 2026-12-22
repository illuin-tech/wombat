import { describe, expect, it } from 'vitest'
import type { AssetHistoryEntry } from '@/services/api/environments'
import { changeSummary, fieldText } from './assetHistory'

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

describe('fieldText', () => {
  it('shows a string as is, other values as JSON, and none as a dash', () => {
    expect(fieldText('FRA')).toBe('FRA')
    expect(fieldText(['a', 'b'])).toBe('["a","b"]')
    expect(fieldText(null)).toBe('—')
  })
})
