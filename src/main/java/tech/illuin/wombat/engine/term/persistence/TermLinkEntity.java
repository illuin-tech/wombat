package tech.illuin.wombat.engine.term.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * A term's link to its wombat term, its head: one at most (D4). A wombat term's own link names its parent anchor.
 */
@Entity
@Table(name = "term_links")
@IdClass(TermEntity.Key.class)
public class TermLinkEntity
{
    @Id @Column(nullable = false)
    public String format;

    @Id @Column(nullable = false)
    public String term;

    /** A wombat term of the same format, as written */
    @Column(nullable = false)
    public String head;

    /** {@code same} or {@code variant} */
    @Column(nullable = false)
    public String kind;

    /** A variant's relation, e.g. {@code snapshot}, {@code offering}; null for the same thing */
    @Column
    public String relation;

    /** What placed it: {@code rules}, or {@code kept} once the rules no longer place it (D22) */
    @Column(nullable = false)
    public String matcher;

    /** The rules that placed it, e.g. {@code R1 Declared identity: huggingface-id · L4 Undated terms are the model} */
    @Column(nullable = false)
    public String reason;

    /** When it was placed as it is: a run that keeps it as it was keeps the time */
    @Column(name = "linked_at", nullable = false, columnDefinition = "INTEGER")
    public Instant linkedAt;
}
