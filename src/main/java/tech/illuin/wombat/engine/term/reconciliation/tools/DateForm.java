package tech.illuin.wombat.engine.term.reconciliation.tools;

import tech.illuin.wombat.engine.term.reconciliation.tools.ModelKey.KeyDate;

import java.util.Optional;

/**
 * A way vocabularies write a date at the end of a key: {@link ModelKeyParser} tries its forms in order, the first
 * reading the date wins.
 */
public interface DateForm
{
    /** yyyyMMdd or yyyy-MM-dd: {@code 20250929}, {@code 2025-09-29} */
    DateForm FULL = raw -> {
        String digits = raw.replace("-", "");
        return digits.length() == 8 && !raw.matches("\\d{2}-\\d{4}") ? Optional.of(new KeyDate(raw, digits, null, null)) : Optional.empty();
    };

    /** MM-yyyy, Cohere's: {@code 03-2025} */
    DateForm MONTH_YEAR = raw -> {
        if (!raw.matches("\\d{2}-\\d{4}"))
            return Optional.empty();
        int month = Integer.parseInt(raw.substring(0, 2));
        return month >= 1 && month <= 12 ? Optional.of(new KeyDate(raw, null, null, raw.substring(5) + raw.substring(0, 2))) : Optional.empty();
    };

    /** MMdd or MM-dd: {@code 0731}, {@code 04-28} */
    DateForm MONTH_DAY = raw -> {
        String digits = raw.replace("-", "");
        if (digits.length() != 4 || raw.matches("\\d{2}-\\d{4}"))
            return Optional.empty();
        int month = Integer.parseInt(digits.substring(0, 2));
        int day = Integer.parseInt(digits.substring(2));
        return month >= 1 && month <= 12 && day >= 1 && day <= 31 ? Optional.of(new KeyDate(raw, null, digits, null)) : Optional.empty();
    };

    /** yyMM, Mistral's and Qwen's versions, years 22 to 29 only so that it never reads a month and day: {@code 2507} */
    DateForm YEAR_MONTH = raw -> {
        if (!raw.matches("\\d{4}"))
            return Optional.empty();
        int year = Integer.parseInt(raw.substring(0, 2));
        int month = Integer.parseInt(raw.substring(2));
        return year >= 22 && year <= 29 && month >= 1 && month <= 12 ? Optional.of(new KeyDate(raw, null, null, raw)) : Optional.empty();
    };

    /**
     * @param raw the digits a key ends with, after its last {@code -}: {@code 20250929}, {@code 2025-09-29},
     *            {@code 03-2025}, {@code 04-28} or {@code 2507}
     * @return the date it writes in this form, empty when it writes none
     */
    Optional<KeyDate> read(String raw);
}
