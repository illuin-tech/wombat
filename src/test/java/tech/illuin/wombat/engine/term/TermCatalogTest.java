package tech.illuin.wombat.engine.term;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ServerProviderId;
import tech.illuin.wombat.core.term.Referential;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.Vocabulary;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TermCatalogTest
{
    private static final Vocabulary BOAVIZTA = Vocabulary.of("boavizta");
    private static final Vocabulary ECOLOGITS = Vocabulary.of("ecologits");

    @Test
    void search_findsNothingBeforeTheFirstListing()
    {
        TermCatalog catalog = new TermCatalog(Map.of("boavizta", listing(BOAVIZTA, List.of(CloudInstanceId.of(BOAVIZTA, "m5.large")))));

        assertEquals(List.of(), catalog.search(CloudInstanceId.class, "", 10));
    }

    @Test
    void search_findsTheTermsOfATypeContainingTheQuery_thoseStartingWithItFirst()
    {
        TermCatalog catalog = new TermCatalog(Map.of("boavizta", listing(BOAVIZTA, List.of(
            ServerProviderId.of(BOAVIZTA, "aws"),
            CloudInstanceId.of(BOAVIZTA, "xm5.large"),
            CloudInstanceId.of(BOAVIZTA, "m5.large"),
            CloudInstanceId.of(BOAVIZTA, "M5.XLARGE"),
            CloudInstanceId.of(BOAVIZTA, "dev1-s")
        ))));
        catalog.refresh();

        assertEquals(List.of("boavizta:m5.large", "boavizta:M5.XLARGE", "boavizta:xm5.large"), values(catalog.search(CloudInstanceId.class, "M5", 10)));
        assertEquals(List.of("boavizta:aws"), values(catalog.search(ServerProviderId.class, null, 10)));
        assertEquals(List.of("boavizta:m5.large"), values(catalog.search(CloudInstanceId.class, "m5", 1)));
    }

    @Test
    void search_followsTheOrderOfTheModules()
    {
        Vocabulary other = Vocabulary.of("other");
        Map<String, Referential> referentials = new LinkedHashMap<>();
        referentials.put("ecologits", listing(ECOLOGITS, List.of(ModelId.of(ECOLOGITS, "gpt-4o"))));
        referentials.put("other", listing(other, List.of(ModelId.of(other, "gpt-4o-mini"))));
        TermCatalog catalog = new TermCatalog(referentials);
        catalog.refresh();

        assertEquals(List.of("ecologits:gpt-4o", "other:gpt-4o-mini"), values(catalog.search(ModelId.class, "gpt", 10)));
    }

    @Test
    void refresh_keepsTheTermsAReferentialListedBefore_whenItFails()
    {
        List<List<Term>> listings = new ArrayList<>(List.of(List.of(ModelId.of(ECOLOGITS, "gpt-4o"))));
        TermCatalog catalog = new TermCatalog(Map.of("ecologits", new Referential()
        {
            @Override
            public Vocabulary vocabulary()
            {
                return ECOLOGITS;
            }

            @Override
            public List<Term> terms()
            {
                if (listings.isEmpty())
                    throw new IllegalStateException("Ecologits is down");
                return listings.removeFirst();
            }
        }));

        catalog.refresh();
        catalog.refresh();

        assertEquals(List.of("ecologits:gpt-4o"), values(catalog.search(ModelId.class, "", 10)));
    }

    @Test
    void vocabulary_tellsTheVocabularyAModuleDeclares()
    {
        TermCatalog catalog = new TermCatalog(Map.of("boavizta", listing(BOAVIZTA, List.of())));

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

    private static List<String> values(List<Term> terms)
    {
        return terms.stream().map(Term::value).toList();
    }

    private static Referential listing(Vocabulary vocabulary, List<Term> terms)
    {
        return new Referential()
        {
            @Override
            public Vocabulary vocabulary()
            {
                return vocabulary;
            }

            @Override
            public List<Term> terms()
            {
                return terms;
            }
        };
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
        public List<Term> terms()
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
