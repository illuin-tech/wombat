package tech.illuin.wombat.engine.term.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * A wombat term no run produces any more, with the one that holds most of its former terms: assets naming it keep
 * resolving through it (D17).
 */
@Entity
@Table(name = "term_retired_keys")
@IdClass(TermEntity.Key.class)
public class TermRetiredKeyEntity
{
    @Id @Column(nullable = false)
    public String format;

    @Id @Column(nullable = false)
    public String term;

    @Column(nullable = false)
    public String successor;

    @Column(name = "retired_at", nullable = false, columnDefinition = "INTEGER")
    public Instant retiredAt;
}
