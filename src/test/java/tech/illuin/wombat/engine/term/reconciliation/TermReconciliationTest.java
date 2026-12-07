package tech.illuin.wombat.engine.term.reconciliation;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.engine.term.TermFormat;
import tech.illuin.wombat.engine.term.persistence.TermEntity;
import tech.illuin.wombat.engine.term.persistence.TermLinkEntity;
import tech.illuin.wombat.engine.term.persistence.TermLinkRepository.Applied;
import tech.illuin.wombat.engine.term.persistence.TermLinkRepository;
import tech.illuin.wombat.engine.term.persistence.TermReconciliationEntity;
import tech.illuin.wombat.engine.term.persistence.TermReconciliationRepository;
import tech.illuin.wombat.engine.term.persistence.TermRepository;
import tech.illuin.wombat.engine.term.persistence.TermRetiredKeyEntity;
import tech.illuin.wombat.engine.term.reconciliation.result.Link;
import tech.illuin.wombat.engine.term.reconciliation.result.Unlinked;
import tech.illuin.wombat.engine.term.reconciliation.run.Coverage;
import tech.illuin.wombat.engine.term.reconciliation.run.FormatKpis;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * On the test's SQLite database; {@link PostgresTermReconciliationTest} runs the same on Postgres.
 */
@QuarkusTest
class TermReconciliationTest
{
    private static final Instant NOW = Instant.parse("2026-12-06T06:00:00Z");
    private static final String FORMAT = TermFormat.MODEL_ID.format();

    @Inject
    TermReconciler reconciler;

    @Inject
    TermRepository terms;

    @Inject
    TermLinkRepository links;

    @Inject
    TermReconciliationRepository runs;

    @Inject
    EntityManager entityManager;

    @BeforeEach
    void emptyTheTerms()
    {
        QuarkusTransaction.requiringNew().run(() -> {
            for (String table : List.of("terms", "term_links", "term_vocabularies", "term_reconciliations", "term_retired_keys"))
                this.entityManager.createNativeQuery("DELETE FROM " + table).executeUpdate();
            this.entityManager.createNativeQuery("UPDATE term_reconciliation_lock SET owner = NULL, locked_until = NULL").executeUpdate();
        });
    }

    @Test
    void run_mintsAWombatTermPerAnchor_andLinksItsTerms_withTheirReasons()
    {
        this.list("hf", model("hf:Qwen/Qwen3-32B", Map.of("parameters", MetadataValue.numeric(32762123264L, null))));
        this.list("modelsdev", model("modelsdev:alibaba/qwen3-32b", Map.of("parameters", MetadataValue.numeric(32800000000L, null), "context-length", MetadataValue.numeric(131072, null))));

        Optional<Applied> applied = this.reconciliation("node-a").run();

        assertEquals(Optional.of(new Applied(2, 0, 0, 0)), applied);
        assertEquals(link("wombat:qwen3-32b", "same", null), this.link("hf:Qwen/Qwen3-32B"));
        assertEquals(link("wombat:qwen3-32b", "same", null), this.link("modelsdev:alibaba/qwen3-32b"));
        assertTrue(this.linkEntity("hf:Qwen/Qwen3-32B").reason.contains("L4"));
        TermEntry anchor = this.terms.entry(TermFormat.MODEL_ID, "wombat:qwen3-32b").orElseThrow();
        /* the counts agree within 5 %: the most common, here the first given; the one key a term gives is the anchor's */
        assertEquals(MetadataValue.numeric(32762123264L, null), anchor.metadata().get("parameters"));
        assertEquals(MetadataValue.numeric(131072, null), anchor.metadata().get("context-length"));
        TermReconciliationEntity run = this.entityManager.find(TermReconciliationEntity.class, NOW);
        assertNotNull(run.finishedAt);
        assertEquals(2L, run.added);
    }

    @Test
    void run_changesNothing_whenItsInputsDidNot()
    {
        this.list("hf", model("hf:Qwen/Qwen3-32B", Map.of()));
        this.list("modelsdev", model("modelsdev:alibaba/qwen3-32b", Map.of()));
        this.reconciliation("node-a").run();
        Instant linked = this.linkEntity("hf:Qwen/Qwen3-32B").linkedAt;

        Optional<Applied> again = this.reconciliation("node-a", NOW.plusSeconds(60)).run();

        assertEquals(Optional.of(Applied.NONE), again);
        assertEquals(linked, this.linkEntity("hf:Qwen/Qwen3-32B").linkedAt);
    }

    /* "qwen-3-5" wins its tie alphabetically; a third vocabulary writing qwen-3.5 makes it the most common */
    @Test
    void run_retiresAKeyItNoLongerProduces_toTheAnchorHoldingItsTerms()
    {
        this.list("hf", model("hf:Qwen/qwen-3.5", Map.of()));
        this.list("modelsdev", model("modelsdev:alibaba/qwen-3-5", Map.of()));
        this.reconciliation("node-a").run();
        assertEquals("wombat:qwen-3-5", this.link("hf:Qwen/qwen-3.5").head);

        this.list("openrouter", model("openrouter:qwen/qwen-3.5", Map.of()));
        Optional<Applied> applied = this.reconciliation("node-a", NOW.plusSeconds(60)).run();

        assertEquals(Optional.of(new Applied(1, 2, 0, 1)), applied);
        assertEquals("wombat:qwen-3.5", this.link("modelsdev:alibaba/qwen-3-5").head);
        TermRetiredKeyEntity retired = this.entityManager.find(TermRetiredKeyEntity.class, new TermEntity.Key(FORMAT, "wombat:qwen-3-5"));
        assertEquals("wombat:qwen-3.5", retired.successor);
        assertTrue(this.terms.entry(TermFormat.MODEL_ID, "wombat:qwen-3-5").isEmpty());
    }

    @Test
    void run_keepsWhatItDid_onTheLatestRunOnly_andItsFigures_onEveryRun()
    {
        this.list("hf", model("hf:Qwen/Qwen3-32B", Map.of()), model("hf:Qwen/Qwen3-8B", Map.of()));
        this.list("modelsdev", model("modelsdev:alibaba/qwen3-32b", Map.of()));
        this.reconciliation("node-a").run();
        this.reconciliation("node-a", NOW.plusSeconds(60)).run();

        TermReconciliationEntity first = QuarkusTransaction.requiringNew().call(() -> this.entityManager.find(TermReconciliationEntity.class, NOW));
        TermReconciliationEntity latest = this.runs.latest().orElseThrow();
        assertEquals(NOW.plusSeconds(60), latest.startedAt);
        assertNull(first.rules);
        assertNotNull(first.kpis);
        FormatKpis models = this.runs.kpis(latest).stream().filter(kpis -> kpis.format().equals(FORMAT)).findFirst().orElseThrow();
        assertEquals(3, models.terms());
        assertEquals(1, models.anchors());
        assertEquals(1, models.unlinked());
        assertEquals(3, models.listed());
        assertEquals(2, models.matched());
        assertEquals(List.of(new Coverage("hf", 2, 1, 0, 0, 1), new Coverage("modelsdev", 1, 1, 0, 0, 0)), models.coverage());
        Unlinked alone = this.runs.unlinked(latest).get(FORMAT).get("single-vocabulary group").getFirst();
        assertEquals("hf:Qwen/Qwen3-8B", alone.term());
        assertTrue(this.runs.rules(latest).get(FORMAT).stream().anyMatch(trace -> trace.info().id().equals("L4") && trace.targets().containsKey("hf:Qwen/Qwen3-32B")));
    }

    @Test
    void run_isSkipped_whileAnotherInstanceHoldsTheLock()
    {
        this.list("hf", model("hf:Qwen/Qwen3-32B", Map.of()));
        this.list("modelsdev", model("modelsdev:alibaba/qwen3-32b", Map.of()));
        assertTrue(this.links.claim("node-b", NOW, NOW.plus(TermReconciliation.LOCK)));

        assertEquals(Optional.empty(), this.reconciliation("node-a").run());
        assertEquals(Optional.of(new Applied(2, 0, 0, 0)), this.reconciliation("node-a", NOW.plus(TermReconciliation.LOCK).plusSeconds(1)).run());
    }

    private TermReconciliation reconciliation(String owner)
    {
        return this.reconciliation(owner, NOW);
    }

    private TermReconciliation reconciliation(String owner, Instant now)
    {
        return new TermReconciliation(this.reconciler, this.terms, this.links, this.runs, owner, Clock.fixed(now, ZoneOffset.UTC));
    }

    private void list(String vocabulary, TermEntry... entries)
    {
        this.terms.saveListing(Vocabulary.of(vocabulary), vocabulary, List.of(entries), NOW, Duration.ofDays(3));
    }

    private Link link(String term)
    {
        TermLinkEntity entity = this.linkEntity(term);
        return link(entity.head, entity.kind, entity.relation);
    }

    private TermLinkEntity linkEntity(String term)
    {
        return QuarkusTransaction.requiringNew().call(() -> this.entityManager.find(TermLinkEntity.class, new TermEntity.Key(FORMAT, term)));
    }

    private static Link link(String head, String kind, String relation)
    {
        return new Link(head, kind, relation);
    }

    private static TermEntry model(String term, Map<String, MetadataValue> metadata)
    {
        return new TermEntry(ModelId.of(term), null, metadata);
    }

    /** A link as the run writes it, its reason aside */
    private record Link(String head, String kind, String relation) {}
}
