package tech.illuin.wombat.engine.term.reconciliation;

import tech.illuin.wombat.core.term.TermEntry;

import java.util.Objects;

/**
 * A listed term, as the rules read it.
 *
 * @param entry the entry its referential gives
 */
public record Candidate(TermEntry entry)
{
    public Candidate
    {
        Objects.requireNonNull(entry, "entry cannot be null");
    }

    /** As written, e.g. {@code hf:Qwen/Qwen3-32B} */
    public String term()
    {
        return this.entry.term().value();
    }

    public String vocabulary()
    {
        return this.entry.term().vocabulary().prefix();
    }

    public String key()
    {
        return this.entry.term().key();
    }

    public String name()
    {
        return this.entry.name();
    }
}
