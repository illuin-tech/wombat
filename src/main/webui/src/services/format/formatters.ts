/* Port of tech.illuin.wombat.ui.TemplateFormatters. */

type Instant = Date | string | number | null | undefined

function toDate(instant: Instant): Date | null {
  if (instant === null || instant === undefined || instant === '') return null
  const date = instant instanceof Date ? instant : new Date(instant)
  return Number.isNaN(date.getTime()) ? null : date
}

function pad(value: number): string {
  return String(value).padStart(2, '0')
}

/** `yyyy-MM-ddTHH:mm` in UTC, the format of the `from`/`to` query parameters. */
export function asLocalDateTime(instant: Instant): string {
  const date = toDate(instant)
  if (!date) return ''
  return `${date.getUTCFullYear()}-${pad(date.getUTCMonth() + 1)}-${pad(date.getUTCDate())}T${pad(date.getUTCHours())}:${pad(date.getUTCMinutes())}`
}

/** Instant.toString(): ISO-8601 in UTC, without milliseconds when they are zero. */
export function asIsoUtc(instant: Instant): string {
  const date = toDate(instant)
  if (!date) return ''
  return date.toISOString().replace('.000Z', 'Z')
}

export function asPercent(value: number | null | undefined): string {
  if (value === null || value === undefined) return '—'
  return `${(value * 100).toFixed(2)}%`
}

/** What separates groups of thousands: a narrow space, which never breaks a number over two lines. */
const THOUSANDS = '\u202F'

/** `text`, a number as written, its integer part in groups of thousands, e.g. `1 234 567.5`. */
export function groupThousands(text: string): string {
  return text.replace(/^(-?)(\d+)/, (_, sign: string, digits: string) => sign + digits.replace(/\B(?=(\d{3})+$)/g, THOUSANDS))
}

/** A number to 2 decimals at most, its thousands grouped, e.g. `1 340`, `3.14`; a tiny one in E notation; "—" for none. Counts read best this way. */
export function asDecimal(value: number | null | undefined): string {
  if (value === null || value === undefined || Number.isNaN(value)) return '—'
  if (value !== 0 && Math.abs(value) < 0.005) {
    const [mantissa, exponent] = value.toExponential(2).split('e')
    const trimmed = mantissa.replace(/\.?0+$/, '')
    const sign = exponent.startsWith('-') ? '-' : '+'
    return `${trimmed}E${sign}${Number(exponent.replace(/^[+-]/, ''))}`
  }
  return groupThousands(value.toFixed(2).replace(/\.?0+$/, ''))
}

/** From how far a quantity is written in thousands: below, its digits grouped read well enough. */
const IN_THOUSANDS = 100_000

/**
 * A physical value or an amount, from 100,000 up in thousands, e.g. `250K`, `1 340K`; below, as {@link asDecimal} writes
 * it, e.g. `99 500`. It stops at K: `12 500K kgCO2eq` reads as 12,500 tonnes, where M would hide the unit's scale.
 */
export function asQuantity(value: number | null | undefined): string {
  if (value === null || value === undefined || Number.isNaN(value) || Math.abs(value) < IN_THOUSANDS) return asDecimal(value)
  return `${asDecimal(value / 1000)}K`
}

/** An amount per currency as shown, never converted, e.g. "12.5 EUR + 1 340 USD"; empty for none. */
export function moneyText(money: Readonly<Record<string, number>>): string {
  return Object.entries(money).map(([currency, value]) => `${asQuantity(value)} ${currency}`).join(' + ')
}

const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']

/** `MMM d, yyyy HH:mm 'UTC'`, as the users page displayed dates, or "—". */
export function asUserDate(instant: Instant): string {
  const date = toDate(instant)
  if (!date) return '—'
  return `${MONTHS[date.getUTCMonth()]} ${date.getUTCDate()}, ${date.getUTCFullYear()} ${pad(date.getUTCHours())}:${pad(date.getUTCMinutes())} UTC`
}

/** Displays the inclusive UTC calendar days covered by an exclusive-end time range. */
export function formatUtcDayRange(start: Instant, end: Instant): string {
  const startDate = toDate(start)
  const endDate = toDate(end)
  const formatter = new Intl.DateTimeFormat('en-US', {year: 'numeric', month: 'short', day: 'numeric', timeZone: 'UTC'})
  const format = (date: Date | null) => date ? formatter.format(date) : '—'
  const inclusiveEnd = endDate ? new Date(endDate.getTime() - 1) : null
  return `${format(startDate)} → ${format(inclusiveEnd)} (UTC)`
}
