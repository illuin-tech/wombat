package tech.illuin.wombat.engine.term;

import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.Vocabulary;

/**
 * A term a module knows, as the API serves it.
 *
 * @param term       as written, which an asset property takes, e.g. {@code ecologits:llama3:8b}
 * @param vocabulary the vocabulary of the module knowing it, e.g. {@code ecologits}
 * @param key        the term within its vocabulary, e.g. {@code llama3:8b}
 */
public record TermEntry(
    Term term,
    Vocabulary vocabulary,
    String key
) {
    public static TermEntry of(Term term)
    {
        return new TermEntry(term, term.vocabulary(), term.key());
    }
}
