package tech.illuin.wombat.engine.term.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * What the latest listing of a module's vocabulary got. The wombat vocabulary, which no module declares, has none.
 */
@Entity
@Table(name = "term_vocabularies")
public class TermVocabularyEntity
{
    @Id @Column(nullable = false)
    public String vocabulary;

    /** The full name of the module declaring it. */
    @Column(nullable = false)
    public String module;

    @Column(name = "refreshed_at", columnDefinition = "INTEGER")
    public Instant refreshedAt;

    @Column(name = "failed_at", columnDefinition = "INTEGER")
    public Instant failedAt;

    @Column
    public String error;
}
