package tech.illuin.wombat.engine.term;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.asset.term.ServerProviderId;
import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.core.term.Referential;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.Vocabulary;

import java.time.Clock;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

class TermCatalogTest
{
    private static final Vocabulary BOAVIZTA = Vocabulary.of("boavizta");
    private static final Vocabulary ECOLOGITS = Vocabulary.of("ecologits");
    private static final Vocabulary OPENROUTER = Vocabulary.of("openrouter");
    private static final Instant NOW = Instant.parse("2026-12-03T06:00:00Z");

    @Test
    void search_findsNothingBeforeTheFirstListing()
    {
        TermCatalog catalog = new TermCatalog(Map.of("boavizta", listing(BOAVIZTA, CloudInstanceId.of(BOAVIZTA, "m5.large"))));

        assertEquals(new TermPage(0, List.of()), catalog.search(CloudInstanceId.class, null, "", 0, 10));
    }

    @Test
    void search_findsTheTermsOfATypeContainingTheQuery_thoseStartingWithItFirst_inAlphabeticalOrder()
    {
        TermCatalog catalog = new TermCatalog(Map.of("boavizta", listing(BOAVIZTA,
            ServerProviderId.of(BOAVIZTA, "aws"),
            CloudInstanceId.of(BOAVIZTA, "xm5.large"),
            CloudInstanceId.of(BOAVIZTA, "M5.XLARGE"),
            CloudInstanceId.of(BOAVIZTA, "m5.large"),
            CloudInstanceId.of(BOAVIZTA, "dev1-s")
        )));
        catalog.refresh();

        assertEquals(List.of("boavizta:m5.large", "boavizta:M5.XLARGE", "boavizta:xm5.large"), values(catalog.search(CloudInstanceId.class, null, "M5", 0, 10)));
        assertEquals(List.of("boavizta:dev1-s", "boavizta:m5.large", "boavizta:M5.XLARGE", "boavizta:xm5.large"), values(catalog.search(CloudInstanceId.class, null, null, 0, 10)));
        assertEquals(List.of("boavizta:aws"), values(catalog.search(ServerProviderId.class, null, "", 0, 10)));
    }

    @Test
    void search_servesAPage_withHowManyMatchInAll()
    {
        TermCatalog catalog = new TermCatalog(Map.of("boavizta", listing(BOAVIZTA,
            CloudInstanceId.of(BOAVIZTA, "a1"), CloudInstanceId.of(BOAVIZTA, "a2"), CloudInstanceId.of(BOAVIZTA, "a3"), CloudInstanceId.of(BOAVIZTA, "a4")
        )));
        catalog.refresh();

        TermPage page = catalog.search(CloudInstanceId.class, null, "a", 1, 2);

        assertEquals(4, page.total());
        assertEquals(List.of("boavizta:a2", "boavizta:a3"), values(page));
        assertEquals(List.of(), catalog.search(CloudInstanceId.class, null, "a", 10, 2).entries());
    }

    @Test
    void search_acrossTypesAndVocabularies_filteredOnOneVocabulary_matchingNamesToo()
    {
        Map<String, Referential> referentials = new LinkedHashMap<>();
        referentials.put("ecologits", listing(ECOLOGITS, ModelId.of(ECOLOGITS, "claude-sonnet-4-5"), ModelProviderId.of(ECOLOGITS, "anthropic")));
        referentials.put("openrouter", describing(OPENROUTER, new TermEntry(ModelId.of(OPENROUTER, "anthropic/claude-4.5-sonnet-20250929"), "Anthropic: Claude Sonnet 4.5", Map.of())));
        TermCatalog catalog = new TermCatalog(referentials);
        catalog.refresh();

        assertEquals(
            List.of("ecologits:anthropic", "openrouter:anthropic/claude-4.5-sonnet-20250929", "ecologits:claude-sonnet-4-5"),
            values(catalog.search(null, null, "", 0, 10))
        );
        assertEquals(List.of("openrouter:anthropic/claude-4.5-sonnet-20250929"), values(catalog.search(ModelId.class, OPENROUTER, "", 0, 10)));
        assertEquals(List.of("openrouter:anthropic/claude-4.5-sonnet-20250929"), values(catalog.search(ModelId.class, null, "Claude Sonnet", 0, 10)));
    }

    @Test
    void entry_findsATermByItsTypeAndValue()
    {
        TermEntry described = new TermEntry(ModelId.of(ECOLOGITS, "claude-fable-5"), null, Map.of("architecture", MetadataValue.text("moe")));
        TermCatalog catalog = new TermCatalog(Map.of("ecologits", describing(ECOLOGITS, described, TermEntry.of(ModelProviderId.of(ECOLOGITS, "claude-fable-5")))));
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
        }), clock);

        catalog.refresh();
        clock.now = NOW.plusSeconds(3600);
        catalog.refresh();

        assertEquals(List.of("ecologits:gpt-4o"), values(catalog.search(ModelId.class, null, "", 0, 10)));
        assertEquals(
            List.of(new VocabularyState(ECOLOGITS, "ecologits", 1, Map.of("model-id", 1L), NOW, NOW.plusSeconds(3600), "Ecologits is down")),
            catalog.vocabularies()
        );
    }

    @Test
    void vocabularies_countTheTermsOfEachFormat_thoseListingTheMostFirst()
    {
        Map<String, Referential> referentials = new LinkedHashMap<>();
        referentials.put("anthropic", listing(Vocabulary.of("anthropic")));
        referentials.put("boavizta", listing(BOAVIZTA, ServerProviderId.of(BOAVIZTA, "aws"), CloudInstanceId.of(BOAVIZTA, "m5.large"), CloudInstanceId.of(BOAVIZTA, "c5.large")));
        TermCatalog catalog = new TermCatalog(referentials, Clock.fixed(NOW, ZoneOffset.UTC));
        catalog.refresh();

        List<VocabularyState> vocabularies = catalog.vocabularies();

        assertEquals(new VocabularyState(BOAVIZTA, "boavizta", 3, Map.of("server-provider-id", 1L, "cloud-instance-id", 2L), NOW, null, null), vocabularies.get(0));
        assertEquals(new VocabularyState(Vocabulary.of("anthropic"), "anthropic", 0, Map.of(), NOW, null, null), vocabularies.get(1));
    }

    @Test
    void vocabularies_areListedBeforeTheirTerms()
    {
        TermCatalog catalog = new TermCatalog(Map.of("boavizta", listing(BOAVIZTA, CloudInstanceId.of(BOAVIZTA, "m5.large"))));

        VocabularyState state = catalog.vocabularies().getFirst();

        assertEquals(0, state.total());
        assertNull(state.refreshedAt());
    }

    @Test
    void vocabulary_tellsTheVocabularyAModuleDeclares()
    {
        TermCatalog catalog = new TermCatalog(Map.of("boavizta", listing(BOAVIZTA)));

        assertEquals(Optional.of(BOAVIZTA), catalog.vocabulary("boavizta"));
        assertTrue(catalog.vocabulary("kepler").isEmpty());
    }

    @Test
    void close_closesTheReferentialsHoldingResources()
    {
        ClosingReferential referential = new ClosingReferential();
        new TermCatalog(Map.of("closing", referential)).close();

        assertTrue(referential.closed);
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
                return List.of(entries);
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
