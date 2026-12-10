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
import tech.illuin.wombat.engine.term.persistence.TermLinkRepository.LinkRow;
import tech.illuin.wombat.engine.term.persistence.TermLinkRepository;
import tech.illuin.wombat.engine.term.persistence.TermReconciliationEntity;
import tech.illuin.wombat.engine.term.persistence.TermReconciliationRepository;
import tech.illuin.wombat.engine.term.persistence.TermRepository;
import tech.illuin.wombat.engine.term.reconciliation.result.Flag;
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
            for (String table : List.of("terms", "term_links", "term_vocabularies", "term_reconciliations", "term_reconciliation_rules", "term_reconciliation_targets", "term_reconciliation_flags"))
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
        assertEquals(Optional.of("wombat:qwen-3.5"), this.links.successor(TermFormat.MODEL_ID, "wombat:qwen-3-5"));
        assertTrue(this.terms.entry(TermFormat.MODEL_ID, "wombat:qwen-3-5").isEmpty());
    }

    /* a veto splits the group into two single-vocabulary ones: no anchor, yet each term keeps its head */
    @Test
    void run_keepsTheLinkOfATermItPlacesNowhere_andItsWombatTermListed()
    {
        this.list("hf", model("hf:Qwen/Qwen3-32B", Map.of("parameters", MetadataValue.numeric(32762123264L, null))));
        this.list("modelsdev", model("modelsdev:alibaba/qwen3-32b", Map.of("parameters", MetadataValue.numeric(32800000000L, null))));
        this.reconciliation("node-a").run();

        this.list("modelsdev", model("modelsdev:alibaba/qwen3-32b", Map.of("parameters", MetadataValue.numeric(8000000000L, null))));
        Optional<Applied> applied = this.reconciliation("node-a", NOW.plusSeconds(60)).run();

        assertEquals(Optional.of(new Applied(0, 0, 2, 0)), applied);
        assertEquals(link("wombat:qwen3-32b", "same", null), this.link("hf:Qwen/Qwen3-32B"));
        assertEquals(TermLinkRepository.KEPT, this.linkEntity("hf:Qwen/Qwen3-32B").matcher);
        assertEquals(NOW, this.linkEntity("hf:Qwen/Qwen3-32B").linkedAt);
        assertTrue(this.terms.entry(TermFormat.MODEL_ID, "wombat:qwen3-32b").isPresent());
    }

    /* the rest of its group went to another anchor; once a bridge places the term there too, its old head follows */
    @Test
    void apply_keepsADesertedTermUnderItsHead_thenRetiresTheHeadToWhereItsTermWent()
    {
        this.links.apply(TermFormat.MODEL_ID, List.of(model("wombat:foo", Map.of())), List.of(row("hf:lab/Foo-X", "wombat:foo"), row("modelsdev:lab/foo", "wombat:foo")), NOW);

        Applied deserted = this.links.apply(TermFormat.MODEL_ID, List.of(model("wombat:bar", Map.of())), List.of(row("modelsdev:lab/foo", "wombat:bar")), NOW.plusSeconds(60));

        assertEquals(new Applied(0, 1, 1, 0), deserted);
        assertEquals("wombat:foo", this.linkEntity("hf:lab/Foo-X").head);
        assertEquals(TermLinkRepository.KEPT, this.linkEntity("hf:lab/Foo-X").matcher);
        assertTrue(this.terms.entry(TermFormat.MODEL_ID, "wombat:foo").isPresent());

        Applied bridged = this.links.apply(
            TermFormat.MODEL_ID,
            List.of(model("wombat:bar", Map.of())),
            List.of(row("hf:lab/Foo-X", "wombat:bar"), row("modelsdev:lab/foo", "wombat:bar")),
            NOW.plusSeconds(120)
        );

        assertEquals(new Applied(0, 1, 0, 1), bridged);
        assertEquals(TermLinkRepository.RULES, this.linkEntity("hf:lab/Foo-X").matcher);
        assertTrue(this.terms.entry(TermFormat.MODEL_ID, "wombat:foo").isEmpty());
        assertEquals(Optional.of("wombat:bar"), this.links.successor(TermFormat.MODEL_ID, "wombat:foo"));
    }

    /* a model anchor whose one term sits under its snapshot anchor: the term's kept link keeps both, then both follow it */
    @Test
    void apply_keepsASnapshotAnchorAndItsModel_whileTheirTermStays_thenRetiresBothToWhereItWent()
    {
        LinkRow snapshot = new LinkRow("wombat:m-20250101", "wombat:m", "variant", "snapshot", "test");
        this.links.apply(TermFormat.MODEL_ID, List.of(model("wombat:m", Map.of()), model("wombat:m-20250101", Map.of())), List.of(snapshot, row("hf:lab/M-20250101", "wombat:m-20250101")), NOW);

        assertEquals(new Applied(0, 0, 2, 0), this.links.apply(TermFormat.MODEL_ID, List.of(), List.of(), NOW.plusSeconds(60)));
        assertTrue(this.terms.entry(TermFormat.MODEL_ID, "wombat:m").isPresent());
        assertTrue(this.terms.entry(TermFormat.MODEL_ID, "wombat:m-20250101").isPresent());

        Applied moved = this.links.apply(TermFormat.MODEL_ID, List.of(model("wombat:n", Map.of())), List.of(row("hf:lab/M-20250101", "wombat:n")), NOW.plusSeconds(120));

        assertEquals(new Applied(0, 1, 0, 2), moved);
        assertEquals(Optional.of("wombat:n"), this.links.successor(TermFormat.MODEL_ID, "wombat:m"));
        assertEquals(Optional.of("wombat:n"), this.links.successor(TermFormat.MODEL_ID, "wombat:m-20250101"));
        assertNull(this.linkEntity("wombat:m-20250101"));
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
        assertNotNull(first.kpis);
        assertEquals(ReconciliationPipelines.standard().of(TermFormat.MODEL_ID).orElseThrow().rules().size(), this.runs.rules().get(FORMAT).size());
        FormatKpis models = this.runs.kpis(latest).stream().filter(kpis -> kpis.format().equals(FORMAT)).findFirst().orElseThrow();
        assertEquals(3, models.terms());
        assertEquals(1, models.anchors());
        assertEquals(1, models.unlinked());
        assertEquals(0, models.warnings());
        assertEquals(3, models.listed());
        assertEquals(2, models.matched());
        assertEquals(List.of(new Coverage("hf", 2, 1, 0, 0, 1), new Coverage("modelsdev", 1, 1, 0, 0, 0)), models.coverage());
        assertEquals(List.of(List.of("hf:Qwen/Qwen3-8B")), this.runs.flags(TermFormat.MODEL_ID, RunContext.TOO_FEW_VOCABULARIES, 0, 10).stream().map(Flag::terms).toList());
        assertEquals(List.of(RunContext.TOO_FEW_VOCABULARIES), this.runs.flagsAbout(TermFormat.MODEL_ID, List.of("hf:Qwen/Qwen3-8B"), List.of()).stream().map(Flag::category).toList());
        assertTrue(this.runs.rule(TermFormat.MODEL_ID, "L4").orElseThrow().applied() > 0);
        assertTrue(this.runs.targets(TermFormat.MODEL_ID, "L4", 0, 10).containsKey("hf:Qwen/Qwen3-32B"));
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

    /* a same link, as the rules would place it */
    private static LinkRow row(String term, String head)
    {
        return new LinkRow(term, head, "same", null, "test");
    }

    private static TermEntry model(String term, Map<String, MetadataValue> metadata)
    {
        return new TermEntry(ModelId.of(term), null, metadata);
    }

    /** A link as the run writes it, its reason aside */
    private record Link(String head, String kind, String relation) {}
}
