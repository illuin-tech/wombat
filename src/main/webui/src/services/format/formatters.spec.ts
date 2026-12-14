import { describe, expect, it } from 'vitest'
import { asDecimal, asIsoUtc, asQuantity, groupThousands, asLocalDateTime, asPercent, asUserDate, formatUtcDayRange, moneyText } from '@/services/format/formatters'

describe('formatters (TemplateFormattersTest)', () => {
  it('formats local date times in UTC', () => {
    expect(asLocalDateTime('2026-06-04T13:30:00Z')).toBe('2026-06-04T13:30')
    expect(asLocalDateTime(null)).toBe('')
  })

  it('formats ISO instants without zero milliseconds', () => {
    expect(asIsoUtc('2026-06-04T13:30:00Z')).toBe('2026-06-04T13:30:00Z')
    expect(asIsoUtc(undefined)).toBe('')
  })

  it('formats percentages', () => {
    expect(asPercent(0.425)).toBe('42.50%')
    expect(asPercent(0)).toBe('0.00%')
    expect(asPercent(null)).toBe('—')
  })

  it('formats decimals with trimmed zeros and scientific notation for tiny values', () => {
    expect(asDecimal(3.14)).toBe('3.14')
    expect(asDecimal(5)).toBe('5')
    expect(asDecimal(100)).toBe('100')
    expect(asDecimal(0)).toBe('0')
    expect(asDecimal(0.0001)).toBe('1E-4')
    expect(asDecimal(0.00015)).toBe('1.5E-4')
    expect(asDecimal(null)).toBe('—')
    expect(asDecimal(1234567.5)).toBe('1\u202F234\u202F567.5')
  })

  it('formats user dates like the users page', () => {
    expect(asUserDate('2026-06-04T13:30:00Z')).toBe('Jun 4, 2026 13:30 UTC')
    expect(asUserDate(null)).toBe('—')
  })

  it('formats inclusive UTC day ranges from an exclusive end instant', () => {
    expect(formatUtcDayRange('2026-06-04T00:00:00Z', '2026-06-07T00:00:00Z')).toBe('Jun 4, 2026 → Jun 6, 2026 (UTC)')
    expect(formatUtcDayRange(null, null)).toBe('— → — (UTC)')
  })
})

describe('groupThousands', () => {
  it('groups the integer part of a number by thousands, leaving its decimals and sign', () => {
    expect(groupThousands('1234567.891')).toBe('1\u202F234\u202F567.891')
    expect(groupThousands('-1000')).toBe('-1\u202F000')
    expect(groupThousands('999')).toBe('999')
  })
})

describe('asQuantity', () => {
  it('writes a value from 100,000 up in thousands, never in millions, and a smaller one in full', () => {
    expect(asQuantity(1340)).toBe('1\u202F340')
    expect(asQuantity(99999)).toBe('99\u202F999')
    expect(asQuantity(250000)).toBe('250K')
    expect(asQuantity(123456)).toBe('123.46K')
    expect(asQuantity(1340000)).toBe('1\u202F340K')
    expect(asQuantity(-2500000)).toBe('-2\u202F500K')
    expect(asQuantity(12500000)).toBe('12\u202F500K')
    expect(asQuantity(999.5)).toBe('999.5')
    expect(asQuantity(null)).toBe('—')
  })
})

describe('moneyText', () => {
  it('shows each currency\'s amount, never converted, and nothing for none', () => {
    expect(moneyText({ EUR: 12.5, USD: 3 })).toBe('12.5 EUR + 3 USD')
    expect(moneyText({})).toBe('')
    expect(moneyText({ EUR: 1340 })).toBe('1\u202F340 EUR')
    expect(moneyText({ EUR: 1340000 })).toBe('1\u202F340K EUR')
  })
})
