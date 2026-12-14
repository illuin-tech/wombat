package tech.illuin.wombat.engine.term;

import tech.illuin.wombat.core.term.Vocabulary;

import java.util.regex.Pattern;

/**
 * A search of the catalog.
 *
 * @param format     the format of the terms, any when null
 * @param vocabulary the vocabulary of the terms, any when null
 * @param text       text the term as written or its name contains, ignoring case; any term when blank
 * @param has        a metadata key the terms must give, any term when null
 * @param linked     whether the terms link to a wombat term, or not; any term when null
 * @param sort       the order of the terms
 * @param descending whether {@code sort} runs from the last
 * @param offset     the first term to serve
 * @param limit      how many terms to serve at most
 */
public record TermQuery(
    TermFormat format,
    Vocabulary vocabulary,
    String text,
    String has,
    Boolean linked,
    Sort sort,
    boolean descending,
    int offset,
    int limit
) {
    /* The metadata keys a module may write (TermEntry's): checked before a key reaches the SQL */
    private static final Pattern METADATA_KEY = Pattern.compile("[a-z][a-z0-9]*(-[a-z0-9]+)*");

    public TermQuery
    {
        if (has != null && !METADATA_KEY.matcher(has).matches())
            throw new IllegalArgumentException("Not a metadata key: " + has);
        if (sort == null)
            sort = Sort.KEY;
    }

    /**
     * @return a search of every term {@code text} matches, by key
     */
    public static TermQuery of(TermFormat format, Vocabulary vocabulary, String text, int offset, int limit)
    {
        return new TermQuery(format, vocabulary, text, null, null, Sort.KEY, false, offset, limit);
    }

    /**
     * An order of the terms: by key, the terms starting with the text searched first; by name, terms without one last;
     * by vocabulary; or by a metadata key, its value compared as its type says (a number, a range's min, a price in
     * USD, a text or a timestamp), terms without it last. Ties are by key.
     *
     * @param by          what the terms are ordered by
     * @param metadataKey for {@link By#METADATA}, the key; null otherwise
     */
    public record Sort(By by, String metadataKey)
    {
        public static final Sort KEY = new Sort(By.KEY, null);

        public Sort
        {
            if ((by == By.METADATA) != (metadataKey != null))
                throw new IllegalArgumentException("a metadata key goes with a metadata sort, and only with one");
            if (metadataKey != null && !METADATA_KEY.matcher(metadataKey).matches())
                throw new IllegalArgumentException("Not a metadata key: " + metadataKey);
        }

        /**
         * @param value {@code key}, {@code name}, {@code vocabulary} or {@code metadata.<key>}; {@code key} when null
         */
        public static Sort of(String value)
        {
            if (value == null || value.isBlank())
                return KEY;
            if (value.startsWith("metadata."))
                return new Sort(By.METADATA, value.substring("metadata.".length()));
            return switch (value)
            {
                case "key" -> KEY;
                case "name" -> new Sort(By.NAME, null);
                case "vocabulary" -> new Sort(By.VOCABULARY, null);
                default -> throw new IllegalArgumentException("Not a sort: " + value);
            };
        }

        public enum By
        {
            KEY,
            NAME,
            VOCABULARY,
            METADATA,
        }
    }
}
