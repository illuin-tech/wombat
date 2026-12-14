import { describe, expect, it } from 'vitest'
import { duplicateName } from './simulationList'

describe('simulationList', () => {
  it('names a duplicate after its source', () => {
    expect(duplicateName('What-if')).toBe('What-if (copy)')
  })
})
