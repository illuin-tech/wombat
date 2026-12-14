package tech.illuin.wombat.engine.term;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.core.term.Referential;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.TermResolution.Match;
import tech.illuin.wombat.core.term.TermResolution;
import tech.illuin.wombat.core.term.TermResolver;
import tech.illuin.wombat.core.term.VariantRelation;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.engine.term.persistence.TermLinkRepository;
import tech.illuin.wombat.engine.term.persistence.TermReconciliationRepository;
import tech.illuin.wombat.engine.term.persistence.TermRepository;
import tech.illuin.wombat.engine.term.reconciliation.TermReconciler;
import tech.illuin.wombat.engine.term.reconciliation.TermReconciliation;
import tech.illuin.wombat.engine.term.reconciliation.evidence.TermEvidence;
import tech.illuin.wombat.engine.term.reconciliation.tools.ModelKeyParser;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@QuarkusTest
class CatalogTermResolverTest
{
    private static final Instant NOW = Instant.parse("2026-12-06T06:00:00Z");
    private static final Vocabulary HF = Vocabulary.of("hf");
    private static final Vocabulary OPENROUTER = Vocabulary.of("openrouter");
    private static final Vocabulary ECOLOGITS = Vocabulary.of("ecologits");
    private static final TermEntry SONNET = new TermEntry(ModelId.of(OPENROUTER, "anthropic/claude-4.5-sonnet-20250929"), "Anthropic: Claude Sonnet 4.5", Map.of("router", MetadataValue.flag(false)));

    @Inject
    TermRepository terms;

    @Inject
    TermLinkRepository links;

    @Inject
    TermReconciler reconciler;

    @Inject
    TermReconciliationRepository runs;

    @Inject
    TermGraph graph;

    @Inject
    EntityManager entityManager;

    private TermResolver resolver;

    @BeforeEach
    void listAndReconcile()
    {
        QuarkusTransaction.requiringNew().run(() -> {
            for (String table : List.of("terms", "term_links", "term_vocabularies", "term_reconciliations", "term_reconciliation_rules", "term_reconciliation_targets", "term_reconciliation_flags"))
                this.entityManager.createNativeQuery("DELETE FROM " + table).executeUpdate();
            this.entityManager.createNativeQuery("UPDATE term_reconciliation_lock SET owner = NULL, locked_until = NULL").executeUpdate();
        });
        this.list("hf",
            model("hf:Qwen/Qwen3-32B", Map.of()),
            model("hf:m/big-model", Map.of("parameters", MetadataValue.numeric(120_000_000_000L, null)))
        );
        this.list("modelsdev",
            model("modelsdev:alibaba/qwen3-32b", Map.of()),
            model("modelsdev:m/big-model", Map.of("parameters", MetadataValue.numeric(120_000_000_000L, null)))
        );
        this.list("openrouter", model("openrouter:qwen/qwen3-32b-04-28", Map.of()), model("openrouter:m/big-model-2512", Map.of("parameters", MetadataValue.numeric(675_000_000_000L, null))));
        this.list("ecologits",
            model("ecologits:big-model-2512", Map.of("parameters", MetadataValue.numeric(675_000_000_000L, null))),
            model("ecologits:solo-model", Map.of())
        );
        this.list("openmodels",
            model("openmodels:qwen3-32b", Map.of()),
            model("openmodels:groq/qwen3-32b", Map.of("base-model", MetadataValue.term(ModelId.of("openmodels:qwen3-32b")), "base-model-relation", MetadataValue.text("offering")))
        );
        new TermReconciliation(this.reconciler, this.terms, this.links, this.runs, "test", Clock.fixed(NOW, ZoneOffset.UTC)).run();
        TermCatalog catalog = new TermCatalog(Map.of(), this.terms);
        this.resolver = new CatalogTermResolver(() -> catalog, this.graph, ModelKeyParser.DEFAULT, TermEvidence.DEFAULT);
    }

    @Test
    void resolve_translatesToTheSameTermOfTheVocabulary_andIntoTheWombatOne()
    {
        assertEquals(this.resolution("hf:Qwen/Qwen3-32B", Match.TRANSLATED), this.resolver.resolve(ModelId.of("modelsdev:alibaba/qwen3-32b"), HF));
        assertEquals(this.resolution("qwen3-32b", Match.TRANSLATED), this.resolver.resolve(ModelId.of("modelsdev:alibaba/qwen3-32b"), Vocabulary.WOMBAT));
        assertEquals(this.resolution("modelsdev:alibaba/qwen3-32b", Match.TRANSLATED), this.resolver.resolve(ModelId.of("qwen3-32b"), Vocabulary.of("modelsdev")));
    }

    @Test
    void resolve_approximatesByTheLatestSnapshot_orAVariantByItsModel()
    {
        assertEquals(Optional.of(TermResolution.approximated(this.entry("openrouter:qwen/qwen3-32b-04-28"), VariantRelation.SNAPSHOT)), this.resolver.resolve(ModelId.of("hf:Qwen/Qwen3-32B"), OPENROUTER));
        assertEquals(Optional.of(TermResolution.approximated(this.entry("hf:Qwen/Qwen3-32B"), VariantRelation.OFFERING)), this.resolver.resolve(ModelId.of("openmodels:groq/qwen3-32b"), HF));
    }

    /* the 2512 snapshot is another release, 675B where the model is 120B: estimating with it would be another model */
    @Test
    void resolve_refusesAnApproximationTheMetadataVetoes()
    {
        assertEquals(Optional.empty(), this.resolver.resolve(ModelId.of("hf:m/big-model"), ECOLOGITS));
    }

    /* an Anthropic id no catalog lists: its key is a wombat one, else the key a vocabulary lists unlinked */
    @Test
    void resolve_matchesATermNoCatalogListsByItsKey_elseGuessesByTheKeyTheTargetLists()
    {
        assertEquals(this.resolution("hf:Qwen/Qwen3-32B", Match.TRANSLATED), this.resolver.resolve(ModelId.of("anthropic:qwen3-32b"), HF));
        assertEquals(this.resolution("ecologits:solo-model", Match.GUESSED), this.resolver.resolve(ModelId.of("anthropic:solo-model"), ECOLOGITS));
        assertEquals(Optional.empty(), this.resolver.resolve(ModelId.of("anthropic:nowhere"), HF));
        assertEquals(this.resolution("hf:Qwen/Qwen3-32B", Match.EXACT), this.resolver.resolve(ModelId.of("hf:Qwen/Qwen3-32B"), HF));
    }

    @Test
    void neighbours_areTheTerm_thenWhatNamesTheSameModel_thenWhatIsOneLinkAway()
    {
        List<TermResolution> equivalents = this.resolver.neighbours(ModelId.of("modelsdev:alibaba/qwen3-32b")).toList();

        assertEquals(Match.EXACT, equivalents.getFirst().match());
        assertTrue(equivalents.contains(new TermResolution(this.entry("hf:Qwen/Qwen3-32B"), Match.TRANSLATED)));
        assertTrue(equivalents.stream().anyMatch(equivalent -> equivalent.entry().term().value().equals("wombat:qwen3-32b") && equivalent.match() == Match.TRANSLATED));
        assertTrue(equivalents.stream().anyMatch(equivalent -> equivalent.entry().term().value().equals("openmodels:groq/qwen3-32b") && equivalent.relation() == VariantRelation.OFFERING));
        assertTrue(equivalents.stream().anyMatch(equivalent -> equivalent.entry().term().value().equals("openrouter:qwen/qwen3-32b-04-28") && equivalent.relation() == VariantRelation.SNAPSHOT));
    }

    /* as resolve does: the 675B snapshot's terms are another release, its anchor stays */
    @Test
    void neighbours_leaveOutTheApproximationsTheMetadataVetoes()
    {
        List<String> neighbours = this.resolver.neighbours(ModelId.of("hf:m/big-model")).map(neighbour -> neighbour.term().value()).toList();

        assertTrue(neighbours.contains("modelsdev:m/big-model"), neighbours::toString);
        assertTrue(neighbours.stream().noneMatch(term -> term.equals("ecologits:big-model-2512") || term.equals("openrouter:m/big-model-2512")), neighbours::toString);
    }

    @Test
    void entry_isWhatTheCatalogHolds_asOfItsLastRefresh()
    {
        TermCatalog catalog = new TermCatalog(Map.of("llm-openrouter", referential()), this.terms);
        CatalogTermResolver resolver = new CatalogTermResolver(() -> catalog, this.graph, ModelKeyParser.DEFAULT, TermEvidence.DEFAULT);

        assertTrue(resolver.entry(SONNET.term()).isEmpty());
        catalog.refresh();
        assertEquals(Optional.of(SONNET), resolver.entry(SONNET.term()));
        assertTrue(resolver.entry(ModelId.of("anthropic/claude-4.5-sonnet-20250929")).isEmpty());
    }

    private Optional<TermResolution> resolution(String term, Match match)
    {
        return Optional.of(new TermResolution(this.entry(term), match));
    }

    private TermEntry entry(String term)
    {
        return this.terms.entry(TermFormat.MODEL_ID, ModelId.of(term).value()).orElseThrow();
    }

    private void list(String vocabulary, TermEntry... entries)
    {
        this.terms.saveListing(Vocabulary.of(vocabulary), vocabulary, List.of(entries), NOW, Duration.ofDays(3));
    }

    private static TermEntry model(String term, Map<String, MetadataValue> metadata)
    {
        return new TermEntry(ModelId.of(term), null, metadata);
    }

    private static Referential referential()
    {
        return new Referential()
        {
            @Override
            public Vocabulary vocabulary()
            {
                return OPENROUTER;
            }

            @Override
            public List<TermEntry> entries()
            {
                return List.of(SONNET);
            }
        };
    }
}
