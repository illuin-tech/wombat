package tech.illuin.wombat.engine.term.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

/**
 * A term a module listed, or a wombat term the reconciliation generated, keyed by its format and the term as written.
 */
@Entity
@Table(name = "terms")
@IdClass(TermEntity.Key.class)
public class TermEntity
{
    @Id @Column(nullable = false)
    public String format;

    /** As written, e.g. {@code hf:Qwen/Qwen3-32B}, or {@code wombat:qwen3-32b} for a wombat term. */
    @Id @Column(nullable = false)
    public String term;

    @Column(nullable = false)
    public String vocabulary;

    @Column(name = "term_key", nullable = false)
    public String key;

    @Column
    public String name;

    /** The metadata as JSON, each value a typed {@code MetadataValue}. */
    @Column(nullable = false)
    public String metadata;

    @Column(name = "first_listed_at", nullable = false, columnDefinition = "INTEGER")
    public Instant firstListedAt;

    /** When a listing last held it; null for a wombat term, which no module lists. */
    @Column(name = "listed_at", columnDefinition = "INTEGER")
    public Instant listedAt;

    /** When it counted as no longer listed: searches and resolution skip it, its links stay. */
    @Column(name = "unlisted_at", columnDefinition = "INTEGER")
    public Instant unlistedAt;

    /** A retired wombat term's: the wombat term resolution follows it to; null otherwise */
    @Column
    public String successor;

    public static class Key implements Serializable
    {
        public String format;
        public String term;

        public Key() {}

        public Key(String format, String term)
        {
            this.format = format;
            this.term = term;
        }

        @Override
        public boolean equals(Object other)
        {
            return other instanceof Key key && Objects.equals(this.format, key.format) && Objects.equals(this.term, key.term);
        }

        @Override
        public int hashCode()
        {
            return Objects.hash(this.format, this.term);
        }
    }
}
