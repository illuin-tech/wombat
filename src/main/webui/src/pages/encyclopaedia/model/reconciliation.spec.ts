import { describe, expect, it } from 'vitest'
import type { ReconciliationRule } from '@/domain/termReconciliation'
import { coverageSegments, durationText, settingsText, shareText, stageGroups } from '@/pages/encyclopaedia/model/reconciliation'

const rule = (id: string, stage: ReconciliationRule['stage']): ReconciliationRule => ({ id, stage, name: id, description: '', settings: {}, applied: 0 })

describe('stageGroups', () => {
  it('groups the rules by stage, in the stages\' order, keeping the order they ran in', () => {
    const groups = stageGroups([rule('S1', 'SORT'), rule('S2', 'SORT'), rule('R2', 'GROUP'), rule('V1', 'GUARD')])

    expect(groups.map(group => [group.stage, group.rules.map(rule => rule.id)])).toEqual([
      ['SORT', ['S1', 'S2']],
      ['GUARD', ['V1']],
      ['GROUP', ['R2']],
    ])
  })
})

describe('settingsText', () => {
  it('writes each setting in a line, lists and maps sorted', () => {
    expect(settingsText({ 'min-vocabularies': 2, words: ['it', 'instruct'], 'keep-dots': true, products: { 'azure-ai': 'microsoft', 'amazon-bedrock': 'amazon' } }))
      .toBe('min-vocabularies 2 · words instruct, it · keep-dots yes · products amazon-bedrock → amazon, azure-ai → microsoft')
    expect(settingsText({})).toBe('')
  })
})

describe('coverageSegments', () => {
  it('gives each figure its share of the terms, leaving the empty ones out', () => {
    expect(coverageSegments({ vocabulary: 'hf', terms: 4, same: 2, snapshot: 0, variant: 1, unlinked: 1 })).toEqual([
      { category: 'same', label: 'Same', count: 2, share: 0.5 },
      { category: 'variant', label: 'Other variant', count: 1, share: 0.25 },
      { category: 'unlinked', label: 'Unlinked', count: 1, share: 0.25 },
    ])
  })
})

describe('shareText and durationText', () => {
  it('round a share, showing a tiny one as under 1 %', () => {
    expect(shareText(0.256)).toBe('26 %')
    expect(shareText(0.001)).toBe('<1 %')
    expect(shareText(0)).toBe('0 %')
  })

  it('write a duration in ms or seconds', () => {
    expect(durationText(175)).toBe('175 ms')
    expect(durationText(1240)).toBe('1.2 s')
    expect(durationText(null)).toBe('Running')
  })
})
