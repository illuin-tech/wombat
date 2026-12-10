import { describe, expect, it } from 'vitest'
import type { AssetHistory } from '@/services/api/environments'
import { fieldChanges, orderHistory, profileSummary } from './assetHistory'

describe('orderHistory', () => {
  it('lists the profiles and the configurations newest first', () => {
    const history: AssetHistory = {
      profiles: [
        { id: 1, assetType: 't', profile: {}, validFrom: '2026-01-01', validTo: '2026-02-01', inferred: [] },
        { id: 4, assetType: 't', profile: {}, validFrom: '2026-02-01', validTo: null, inferred: [
          { id: 5, format: 'f', profile: {}, validFrom: '2026-02-01', validTo: '2026-02-10' },
          { id: 6, format: 'f', profile: {}, validFrom: '2026-02-10', validTo: null },
        ] },
      ],
      configurations: [
        { id: 1, assetType: 't', configuration: {}, validFrom: '2026-01-01', validTo: '2026-03-01' },
        { id: 2, assetType: 't', configuration: {}, validFrom: '2026-03-01', validTo: null },
      ],
    }

    const ordered = orderHistory(history)

    expect(ordered.profiles.map(profile => profile.id)).toEqual([4, 1])
    expect(ordered.profiles[0].inferred.map(inferred => inferred.id)).toEqual([6, 5])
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

describe('fieldChanges', () => {
  it('tells each field set otherwise, by path, a list of plain values as one field', () => {
    expect(fieldChanges(
      { instanceType: 'c5a.4xlarge', location: 'FRA', models: [{ name: 'a' }], namespaces: ['x'] },
      { instanceType: 'c5a.2xlarge', location: 'FRA', models: [{ name: 'b' }], namespaces: ['x', 'y'], lifespan: '5y' },
    )).toEqual([
      { path: 'instanceType', before: 'c5a.4xlarge', after: 'c5a.2xlarge' },
      { path: 'lifespan', before: null, after: '5y' },
      { path: 'models[0].name', before: 'a', after: 'b' },
      { path: 'namespaces', before: '[x]', after: '[x, y]' },
    ])
  })

  it('tells nothing for equal values', () => {
    expect(fieldChanges({ a: 1, b: [1, 2] }, { a: 1, b: [1, 2] })).toEqual([])
  })
})
