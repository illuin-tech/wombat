package tech.illuin.wombat.engine.term;

import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.Vocabulary;

import java.util.Map;

/**
 * A term a module knows, with what its vocabulary says about it, as the API serves it.
 *
 * @param format     the format of its type, e.g. {@code model-id}
 * @param term       as written, which an asset property takes, e.g. {@code ecologits:llama3:8b}
 * @param vocabulary the vocabulary of the module knowing it, e.g. {@code ecologits}
 * @param key        the term within its vocabulary, e.g. {@code llama3:8b}
 * @param name       a name to show, null when the vocabulary gives none
 * @param head       the wombat term it links to, as written, e.g. {@code qwen3-32b}; null when it links to none
 * @param metadata   what the vocabulary says about it, by the keys its module documents, each a typed value, e.g.
 *                   {@code {"type": "numeric", "value": 46700000000, "unit": null}}
 */
public record TermEntryResponse(
    String format,
    Term term,
    Vocabulary vocabulary,
    String key,
    String name,
    String head,
    Map<String, MetadataValue> metadata
) {
    public static TermEntryResponse of(TermEntry entry)
    {
        return of(entry, null);
    }

    public static TermEntryResponse of(TermEntry entry, String head)
    {
        return new TermEntryResponse(
            TermFormat.of(entry.term().getClass()).map(TermFormat::format).orElse(null),
            entry.term(),
            entry.term().vocabulary(),
            entry.term().key(),
            entry.name(),
            head,
            entry.metadata()
        );
    }
}
