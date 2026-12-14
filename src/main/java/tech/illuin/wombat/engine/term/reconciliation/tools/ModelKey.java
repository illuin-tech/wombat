package tech.illuin.wombat.engine.term.reconciliation.tools;

/**
 * A model term's key as the rules read it, e.g. {@code anthropic/claude-4.5-sonnet-20250929} as {@code claude-4-5-sonnet},
 * shown {@code claude-4.5-sonnet}, dated 2025-09-29.
 *
 * @param norm   the last path segment, lowercase, {@code .} and {@code _} as {@code -}, its date and moving suffix cut:
 *               what groups compare
 * @param shown  the same with its dots: what an anchor is keyed by (C20)
 * @param date   the date it ends with, null when none
 * @param moving whether it ends with a moving suffix, e.g. {@code -latest}
 */
public record ModelKey(
    String norm,
    String shown,
    KeyDate date,
    boolean moving
) {
    /**
     * Whether two keys name one snapshot: both undated, or of one date, a partial date matching a full one.
     */
    public boolean sameSnapshot(ModelKey other)
    {
        KeyDate a = this.date;
        KeyDate b = other.date;
        if (a == null || b == null)
            return a == null && b == null;
        if (a.full() != null && b.full() != null)
            return a.full().equals(b.full());
        String full = a.full() != null ? a.full() : b.full();
        KeyDate part = a.full() != null ? b : a;
        if (full != null)
            return part.fits(full);
        return a.partial().equals(b.partial());
    }

    /**
     * A date a key ends with, written in one of the {@link DateForm}s: exactly one of {@code full}, {@code monthDay} and
     * {@code yearMonth} is given.
     *
     * @param raw       as written, e.g. {@code 04-28}
     * @param full      yyyyMMdd, e.g. {@code 20250929}
     * @param monthDay  MMdd, e.g. {@code 0428}
     * @param yearMonth yyMM, e.g. {@code 2512}
     */
    public record KeyDate(
        String raw,
        String full,
        String monthDay,
        String yearMonth
    ) {
        /**
         * @return whether this date, partial, can be {@code full}, a yyyyMMdd date
         */
        public boolean fits(String full)
        {
            return this.monthDay != null ? full.substring(4).equals(this.monthDay) : full.substring(2, 6).equals(this.yearMonth);
        }

        /** Its month and day, or its year and month */
        public String partial()
        {
            return this.monthDay != null ? this.monthDay : this.yearMonth;
        }
    }
}
