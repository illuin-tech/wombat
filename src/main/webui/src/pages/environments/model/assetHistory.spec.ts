import { describe, expect, it } from 'vitest'
import type { AssetHistory } from '@/services/api/environments'
import { orderHistory, profileSummary } from './assetHistory'

describe('orderHistory', () => {
  it('lists the profiles and the configurations newest first', () => {
    const history: AssetHistory = {
      profiles: [
        { id: 1, assetType: 't', profile: {}, validFrom: '2026-01-01', validTo: '2026-02-01' },
        { id: 4, assetType: 't', profile: {}, validFrom: '2026-02-01', validTo: null },
      ],
      configurations: [
        { id: 1, assetType: 't', configuration: {}, validFrom: '2026-01-01', validTo: '2026-03-01' },
        { id: 2, assetType: 't', configuration: {}, validFrom: '2026-03-01', validTo: null },
      ],
    }

    const ordered = orderHistory(history)

    expect(ordered.profiles.map(profile => profile.id)).toEqual([4, 1])
    expect(ordered.configurations.map(configuration => configuration.id)).toEqual([2, 1])
  })
})

describe('profileSummary', () => {
  it('shows scalar properties and lists of plain values, and counts nested ones', () => {
    expect(profileSummary({ instanceType: 'c5a.4xlarge', location: 'FRA', models: [{}, {}], cpu: { cores: 4 } }))
      .toBe('instanceType: c5a.4xlarge, location: FRA, models: [2], cpu: {…}')
    expect(profileSummary({ namespaces: ['payments', 'orders'] })).toBe('namespaces: [payments, orders]')
  })

  it('cuts a long summary', () => {
    expect(profileSummary({ key: 'x'.repeat(200) })).toHaveLength(90)
  })
})
