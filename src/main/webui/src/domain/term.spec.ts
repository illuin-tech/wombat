import { describe, expect, it } from 'vitest'
import { termParts } from './term'

describe('termParts', () => {
  it('splits a term at its first colon, when what comes before reads as a vocabulary', () => {
    expect(termParts('ecologits:claude-fable-5')).toEqual({ vocabulary: 'ecologits', key: 'claude-fable-5' })
    expect(termParts('ecologits:llama3:8b')).toEqual({ vocabulary: 'ecologits', key: 'llama3:8b' })
    expect(termParts('wombat:llama3:8b')).toEqual({ vocabulary: 'wombat', key: 'llama3:8b' })
  })

  it('reads anything else as a wombat key written bare', () => {
    expect(termParts('m5.large')).toEqual({ vocabulary: null, key: 'm5.large' })
    expect(termParts('Meta:llama')).toEqual({ vocabulary: null, key: 'Meta:llama' })
    expect(termParts(':llama')).toEqual({ vocabulary: null, key: ':llama' })
    expect(termParts('')).toEqual({ vocabulary: null, key: '' })
  })
})
