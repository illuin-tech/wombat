package tech.illuin.wombat.engine.term;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.asset.term.ServerProviderId;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.core.term.Referential;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.engine.term.TermQuery.Sort;
import tech.illuin.wombat.engine.term.persistence.TermRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * On the test's SQLite database; {@link PostgresTermCatalogTest} runs the same on Postgres.
 */
@QuarkusTest
class TermCatalogTest
{
    private static final Vocabulary BOAVIZTA = Vocabulary.of("boavizta");
    private static final Vocabulary ECOLOGITS = Vocabulary.of("ecologits");
    private static final Vocabulary OPENROUTER = Vocabulary.of("openrouter");
    private static final Instant NOW = Instant.parse("2026-12-03T06:00:00Z");

    @Inject
    TermRepository repository;

    @Inject
    EntityManager entityManager;

    @BeforeEach
    void emptyTheTerms()
    {
        QuarkusTransaction.requiringNew().run(() -> {
            this.entityManager.createNativeQuery("DELETE FROM terms").executeUpdate();
            this.entityManager.createNativeQuery("DELETE FROM term_vocabularies").executeUpdate();
        });
    }

    @Test
    void search_findsNothingBeforeTheFirstListing()
    {
        TermCatalog catalog = this.catalog(Map.of("boavizta", listing(BOAVIZTA, CloudInstanceId.of(BOAVIZTA, "m5.large"))));

        assertEquals(new TermPage(0, List.of()), catalog.search(TermQuery.of(TermFormat.CLOUD_INSTANCE_ID, null, "", 0, 10)));
    }

    @Test
    void search_findsTheTermsOfATypeContainingTheQuery_thoseStartingWithItFirst_inAlphabeticalOrder()
    {
        TermCatalog catalog = this.catalog(Map.of("boavizta", listing(BOAVIZTA,
            ServerProviderId.of(BOAVIZTA, "aws"),
            CloudInstanceId.of(BOAVIZTA, "xm5.large"),
            CloudInstanceId.of(BOAVIZTA, "M5.XLARGE"),
            CloudInstanceId.of(BOAVIZTA, "m5.large"),
            CloudInstanceId.of(BOAVIZTA, "dev1-s")
        )));
        catalog.refresh();

        assertEquals(List.of("boavizta:m5.large", "boavizta:M5.XLARGE", "boavizta:xm5.large"), values(catalog.search(TermQuery.of(TermFormat.CLOUD_INSTANCE_ID, null, "M5", 0, 10))));
        assertEquals(List.of("boavizta:dev1-s", "boavizta:m5.large", "boavizta:M5.XLARGE", "boavizta:xm5.large"), values(catalog.search(TermQuery.of(TermFormat.CLOUD_INSTANCE_ID, null, null, 0, 10))));
        assertEquals(List.of("boavizta:aws"), values(catalog.search(TermQuery.of(TermFormat.SERVER_PROVIDER_ID, null, "", 0, 10))));
    }

    /* the wombat term is the one resolution goes through: it comes first whatever its key */
    @Test
    void search_listsAWombatTermFirst()
    {
        this.catalog(Map.of(
            "ecologits", listing(ECOLOGITS, ModelId.of(ECOLOGITS, "claude-sonnet-4-5")),
            "wombat", listing(Vocabulary.WOMBAT, ModelId.of(Vocabulary.WOMBAT, "sonnet-claude-4-5"))
        )).refresh();

        assertEquals(List.of("wombat:sonnet-claude-4-5", "ecologits:claude-sonnet-4-5"), values(this.repository.search(TermQuery.of(TermFormat.MODEL_ID, null, "claude", 0, 10))));
    }

    @Test
    void search_servesAPage_withHowManyMatchInAll()
    {
        TermCatalog catalog = this.catalog(Map.of("boavizta", listing(BOAVIZTA,
            CloudInstanceId.of(BOAVIZTA, "a1"), CloudInstanceId.of(BOAVIZTA, "a2"), CloudInstanceId.of(BOAVIZTA, "a3"), CloudInstanceId.of(BOAVIZTA, "a4")
        )));
        catalog.refresh();

        TermPage page = catalog.search(TermQuery.of(TermFormat.CLOUD_INSTANCE_ID, null, "a", 1, 2));

        assertEquals(4, page.total());
        assertEquals(List.of("boavizta:a2", "boavizta:a3"), values(page));
        assertEquals(List.of(), catalog.search(TermQuery.of(TermFormat.CLOUD_INSTANCE_ID, null, "a", 10, 2)).entries());
    }

    @Test
    void search_acrossTypesAndVocabularies_filteredOnOneVocabulary_matchingNamesToo()
    {
        Map<String, Referential> referentials = new LinkedHashMap<>();
        referentials.put("ecologits", listing(ECOLOGITS, ModelId.of(ECOLOGITS, "claude-sonnet-4-5"), ModelProviderId.of(ECOLOGITS, "anthropic")));
        referentials.put("openrouter", describing(OPENROUTER, new TermEntry(ModelId.of(OPENROUTER, "anthropic/claude-4.5-sonnet-20250929"), "Anthropic: Claude Sonnet 4.5", Map.of())));
        TermCatalog catalog = this.catalog(referentials);
        catalog.refresh();

        assertEquals(
            List.of("ecologits:anthropic", "openrouter:anthropic/claude-4.5-sonnet-20250929", "ecologits:claude-sonnet-4-5"),
            values(catalog.search(TermQuery.of(null, null, "", 0, 10)))
        );
        assertEquals(List.of("openrouter:anthropic/claude-4.5-sonnet-20250929"), values(catalog.search(TermQuery.of(TermFormat.MODEL_ID, OPENROUTER, "", 0, 10))));
        assertEquals(List.of("openrouter:anthropic/claude-4.5-sonnet-20250929"), values(catalog.search(TermQuery.of(TermFormat.MODEL_ID, null, "Claude Sonnet", 0, 10))));
        assertEquals(List.of(), values(catalog.search(TermQuery.of(TermFormat.MODEL_ID, null, "4_5", 0, 10))));
    }

    /* Prices in USD, ranges by their min, terms without the key last whichever the order */
    @Test
    void search_sortsByAMetadataKey_asItsTypeSays_eitherWay_termsWithoutItLast()
    {
        TermCatalog catalog = this.catalog(Map.of("openrouter", describing(OPENROUTER,
            model("cheap", "Zeta", Map.of("input-price", usd("0.2"), "parameters", MetadataValue.numeric(new BigDecimal("8e9"), null))),
            model("dear", "Alpha", Map.of("input-price", usd("15"), "parameters", MetadataValue.numericRange(new BigDecimal("7e10"), new BigDecimal("4e11"), null))),
            model("mid", null, Map.of("input-price", usd("3"), "parameters", MetadataValue.numeric(new BigDecimal("3.2e10"), null))),
            model("unpriced", "Beta", Map.of())
        )));
        catalog.refresh();

        assertEquals(List.of("openrouter:cheap", "openrouter:mid", "openrouter:dear", "openrouter:unpriced"), values(catalog.search(sorted("metadata.input-price", false))));
        assertEquals(List.of("openrouter:dear", "openrouter:mid", "openrouter:cheap", "openrouter:unpriced"), values(catalog.search(sorted("metadata.input-price", true))));
        assertEquals(List.of("openrouter:cheap", "openrouter:mid", "openrouter:dear", "openrouter:unpriced"), values(catalog.search(sorted("metadata.parameters", false))));
        assertEquals(List.of("openrouter:dear", "openrouter:unpriced", "openrouter:cheap", "openrouter:mid"), values(catalog.search(sorted("name", false))));
        assertEquals(List.of("openrouter:cheap", "openrouter:unpriced", "openrouter:dear", "openrouter:mid"), values(catalog.search(sorted("name", true))));
        assertEquals(List.of("openrouter:unpriced", "openrouter:mid", "openrouter:dear", "openrouter:cheap"), values(catalog.search(sorted("key", true))));
    }

    @Test
    void search_keepsTheTermsGivingAMetadataKey()
    {
        TermCatalog catalog = this.catalog(Map.of("openrouter", describing(OPENROUTER,
            model("priced", null, Map.of("input-price", usd("3"))),
            model("unpriced", null, Map.of("context-length", MetadataValue.numeric(new BigDecimal(131072), null)))
        )));
        catalog.refresh();

        assertEquals(List.of("openrouter:priced"), values(catalog.search(new TermQuery(null, null, "", "input-price", null, Sort.KEY, false, 0, 10))));
        assertThrows(IllegalArgumentException.class, () -> new TermQuery(null, null, "", "input-price'--", null, Sort.KEY, false, 0, 10));
        assertThrows(IllegalArgumentException.class, () -> Sort.of("metadata.Input Price"));
        assertThrows(IllegalArgumentException.class, () -> Sort.of("listed-at"));
    }

    @Test
    void entry_findsATermByItsTypeAndValue_withItsMetadataAsListed()
    {
        TermEntry described = new TermEntry(ModelId.of(ECOLOGITS, "claude-fable-5"), null, Map.of(
            "architecture", MetadataValue.text("moe"),
            "provider", MetadataValue.term(ModelProviderId.of(ECOLOGITS, "anthropic")),
            "input-price", usd("3")
        ));
        TermCatalog catalog = this.catalog(Map.of("ecologits", describing(ECOLOGITS, described, TermEntry.of(ModelProviderId.of(ECOLOGITS, "claude-fable-5")))));
        catalog.refresh();

        assertEquals(Optional.of(described), catalog.entry(ModelId.of("ecologits:claude-fable-5")));
        assertTrue(catalog.entry(ModelId.of("openrouter:claude-fable-5")).isEmpty());
    }

    @Test
    void refresh_keepsTheEntriesAReferentialListedBefore_whenItFails_andSaysWhy()
    {
        List<List<TermEntry>> listings = new ArrayList<>(List.of(List.of(TermEntry.of(ModelId.of(ECOLOGITS, "gpt-4o")))));
        MovingClock clock = new MovingClock();
        TermCatalog catalog = new TermCatalog(Map.of("ecologits", new Referential()
        {
            @Override
            public Vocabulary vocabulary()
            {
                return ECOLOGITS;
            }

            @Override
            public List<TermEntry> entries()
            {
                if (listings.isEmpty())
                    throw new IllegalStateException("Ecologits is down");
                return listings.removeFirst();
            }
        }), this.repository, clock);

        catalog.refresh();
        clock.now = NOW.plusSeconds(3600);
        catalog.refresh();

        assertEquals(List.of("ecologits:gpt-4o"), values(catalog.search(TermQuery.of(TermFormat.MODEL_ID, null, "", 0, 10))));
        assertEquals(
            List.of(new VocabularyState(ECOLOGITS, "ecologits", 1, Map.of("model-id", 1L), NOW, NOW.plusSeconds(3600), "Ecologits is down")),
            catalog.vocabularies()
        );
    }

    @Test
    void refresh_keepsTheEntries_whenAReferentialListsNothingWhereItListedSomeBefore()
    {
        List<List<TermEntry>> listings = new ArrayList<>(List.of(List.of(TermEntry.of(ModelId.of(ECOLOGITS, "gpt-4o"))), List.of()));
        MovingClock clock = new MovingClock();
        TermCatalog catalog = new TermCatalog(Map.of("ecologits", listings(ECOLOGITS, listings)), this.repository, clock);

        catalog.refresh();
        clock.now = NOW.plusSeconds(3600);
        catalog.refresh();

        assertEquals(List.of("ecologits:gpt-4o"), values(catalog.search(TermQuery.of(TermFormat.MODEL_ID, null, "", 0, 10))));
        assertEquals(NOW.plusSeconds(3600), catalog.vocabularies().getFirst().failedAt());
    }

    @Test
    void refresh_leavesOutATermOfAnotherVocabularyThanItsModuleDeclares()
    {
        TermCatalog catalog = this.catalog(Map.of("ecologits", listing(ECOLOGITS, ModelId.of(ECOLOGITS, "gpt-4o"), ModelId.of(OPENROUTER, "openai/gpt-4o"))));

        catalog.refresh();

        assertEquals(List.of("ecologits:gpt-4o"), values(catalog.search(TermQuery.of(TermFormat.MODEL_ID, null, "", 0, 10))));
    }

    /* A listing failing for one author leaves its terms out: they stay a while, then count as unlisted until listed again */
    @Test
    void refresh_unlistsATermNoListingHeld_forThreeDays_andListsItAgainWhenItComesBack()
    {
        TermEntry kept = TermEntry.of(ModelId.of(ECOLOGITS, "gpt-4o"));
        TermEntry dropped = TermEntry.of(ModelId.of(ECOLOGITS, "gpt-3.5-turbo"));
        List<List<TermEntry>> listings = new ArrayList<>(List.of(List.of(kept, dropped), List.of(kept), List.of(kept), List.of(kept, dropped)));
        MovingClock clock = new MovingClock();
        TermCatalog catalog = new TermCatalog(Map.of("ecologits", listings(ECOLOGITS, listings)), this.repository, clock);

        catalog.refresh();
        clock.now = NOW.plus(Duration.ofDays(1));
        catalog.refresh();
        assertTrue(catalog.entry(dropped.term()).isPresent());

        clock.now = NOW.plus(Duration.ofDays(4));
        catalog.refresh();
        assertTrue(catalog.entry(dropped.term()).isEmpty());
        assertEquals(List.of("ecologits:gpt-4o"), values(catalog.search(TermQuery.of(TermFormat.MODEL_ID, null, "", 0, 10))));

        clock.now = NOW.plus(Duration.ofDays(5));
        catalog.refresh();
        assertTrue(catalog.entry(dropped.term()).isPresent());
    }

    /* An asset may still name a term of a module just removed: its terms go stale before they count as unlisted */
    @Test
    void refresh_unlistsTheTermsOfAVocabularyNoModuleDeclaresAnyMore_afterThreeDays()
    {
        MovingClock clock = new MovingClock();
        new TermCatalog(Map.of("ecologits", listing(ECOLOGITS, ModelId.of(ECOLOGITS, "gpt-4o"))), this.repository, clock).refresh();
        TermCatalog without = new TermCatalog(Map.of("boavizta", listing(BOAVIZTA, CloudInstanceId.of(BOAVIZTA, "m5.large"))), this.repository, clock);

        clock.now = NOW.plus(Duration.ofDays(1));
        without.refresh();
        assertTrue(this.repository.entry(TermFormat.MODEL_ID, "ecologits:gpt-4o").isPresent());

        clock.now = NOW.plus(Duration.ofDays(4));
        without.refresh();
        assertTrue(this.repository.entry(TermFormat.MODEL_ID, "ecologits:gpt-4o").isEmpty());
        assertTrue(this.repository.entry(TermFormat.CLOUD_INSTANCE_ID, "boavizta:m5.large").isPresent());
    }

    @Test
    void vocabularies_countTheTermsOfEachFormat_thoseListingTheMostFirst()
    {
        Map<String, Referential> referentials = new LinkedHashMap<>();
        referentials.put("anthropic", listing(Vocabulary.of("anthropic")));
        referentials.put("boavizta", listing(BOAVIZTA, ServerProviderId.of(BOAVIZTA, "aws"), CloudInstanceId.of(BOAVIZTA, "m5.large"), CloudInstanceId.of(BOAVIZTA, "c5.large")));
        TermCatalog catalog = new TermCatalog(referentials, this.repository, Clock.fixed(NOW, ZoneOffset.UTC));
        catalog.refresh();

        List<VocabularyState> vocabularies = catalog.vocabularies();

        assertEquals(new VocabularyState(BOAVIZTA, "boavizta", 3, Map.of("server-provider-id", 1L, "cloud-instance-id", 2L), NOW, null, null), vocabularies.get(0));
        assertEquals(new VocabularyState(Vocabulary.of("anthropic"), "anthropic", 0, Map.of(), NOW, null, null), vocabularies.get(1));
    }

    @Test
    void vocabularies_areListedBeforeTheirTerms()
    {
        TermCatalog catalog = this.catalog(Map.of("boavizta", listing(BOAVIZTA, CloudInstanceId.of(BOAVIZTA, "m5.large"))));

        VocabularyState state = catalog.vocabularies().getFirst();

        assertEquals(0, state.total());
        assertNull(state.refreshedAt());
    }

    @Test
    void vocabulary_tellsTheVocabularyAModuleDeclares()
    {
        TermCatalog catalog = this.catalog(Map.of("boavizta", listing(BOAVIZTA)));

        assertEquals(Optional.of(BOAVIZTA), catalog.vocabulary("boavizta"));
        assertTrue(catalog.vocabulary("kepler").isEmpty());
    }

    @Test
    void close_closesTheReferentialsHoldingResources()
    {
        ClosingReferential referential = new ClosingReferential();
        this.catalog(Map.of("closing", referential)).close();

        assertTrue(referential.closed);
    }

    private TermCatalog catalog(Map<String, Referential> referentials)
    {
        return new TermCatalog(referentials, this.repository, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static TermQuery sorted(String sort, boolean descending)
    {
        return new TermQuery(TermFormat.MODEL_ID, null, "", null, null, Sort.of(sort), descending, 0, 10);
    }

    private static TermEntry model(String key, String name, Map<String, MetadataValue> metadata)
    {
        return new TermEntry(ModelId.of(OPENROUTER, key), name, metadata);
    }

    private static MetadataValue usd(String amount)
    {
        return MetadataValue.price(Money.of(Double.parseDouble(amount), "USD"));
    }

    private static List<String> values(TermPage page)
    {
        return page.entries().stream().map(TermEntry::term).map(Term::value).toList();
    }

    private static Referential listing(Vocabulary vocabulary, Term... terms)
    {
        return describing(vocabulary, Arrays.stream(terms).map(TermEntry::of).toArray(TermEntry[]::new));
    }

    private static Referential describing(Vocabulary vocabulary, TermEntry... entries)
    {
        return listings(vocabulary, new ArrayList<>(List.of(List.of(entries))));
    }

    /* Each listing in turn, the last one again afterwards */
    private static Referential listings(Vocabulary vocabulary, List<List<TermEntry>> listings)
    {
        return new Referential()
        {
            @Override
            public Vocabulary vocabulary()
            {
                return vocabulary;
            }

            @Override
            public List<TermEntry> entries()
            {
                return listings.size() > 1 ? listings.removeFirst() : listings.getFirst();
            }
        };
    }

    /** A clock the test moves forward */
    private static final class MovingClock extends Clock
    {
        private Instant now = NOW;

        @Override
        public Instant instant()
        {
            return this.now;
        }

        @Override
        public ZoneOffset getZone()
        {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone)
        {
            return this;
        }
    }

    /** A referential holding a resource, e.g. its client's connections */
    private static final class ClosingReferential implements Referential, AutoCloseable
    {
        private boolean closed;

        @Override
        public Vocabulary vocabulary()
        {
            return Vocabulary.of("closing");
        }

        @Override
        public List<TermEntry> entries()
        {
            return List.of();
        }

        @Override
        public void close()
        {
            this.closed = true;
        }
    }
}
