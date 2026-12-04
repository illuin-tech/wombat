package tech.illuin.wombat.engine.term;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.module.WombatServices;
import tech.illuin.wombat.core.term.Referential;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.Vocabulary;

import java.time.Clock;
import java.time.Instant;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The terms the modules know, as their referentials last listed them: listing may call a module's system, so requests
 * read what the last {@link #refresh()} got rather than waiting for it.
 */
public class TermCatalog implements AutoCloseable
{
    /* By module name, in the order of the modules */
    private final Map<String, Referential> referentials;
    private final Map<String, Listing> listings;
    private final Clock clock;
    /* Every entry by its term, rebuilt on each refresh: modules look an entry up for each service they evaluate */
    private volatile Map<Term, TermEntry> index;

    private static final Comparator<TermEntry> ALPHABETICAL = Comparator
        .comparing((TermEntry entry) -> entry.term().key(), String.CASE_INSENSITIVE_ORDER)
        .thenComparing(entry -> entry.term().vocabulary().prefix());

    private static final Logger logger = LoggerFactory.getLogger(TermCatalog.class);

    public TermCatalog(Map<String, Referential> referentials)
    {
        this(referentials, Clock.systemUTC());
    }

    public TermCatalog(Map<String, Referential> referentials, Clock clock)
    {
        this.referentials = Collections.unmodifiableMap(new LinkedHashMap<>(referentials));
        this.listings = new ConcurrentHashMap<>();
        this.clock = clock;
        this.index = Map.of();
    }

    /**
     * @return the catalog of the referentials of {@code modules}, built with {@code services}
     */
    public static TermCatalog of(List<WombatModule> modules, WombatServices services)
    {
        Map<String, Referential> referentials = new LinkedHashMap<>();
        for (WombatModule module : modules)
            module.referential().ifPresent(factory -> referentials.put(module.type().name(), factory.create(services)));
        return new TermCatalog(referentials);
    }

    /**
     * @return the vocabulary {@code module} declares, empty when it declares none
     */
    public Optional<Vocabulary> vocabulary(String module)
    {
        return Optional.ofNullable(this.referentials.get(module)).map(Referential::vocabulary);
    }

    /**
     * Lists the entries of every referential again. One failing keeps the entries it listed last time, and says why.
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    public void refresh()
    {
        this.referentials.forEach((module, referential) -> {
            Instant now = this.clock.instant();
            try {
                List<TermEntry> listed = List.copyOf(referential.entries());
                this.listings.put(module, new Listing(listed, now, null, null));
                logger.info("Listed {} term(s) of vocabulary {} from module {}", listed.size(), referential.vocabulary(), module);
            }
            catch (RuntimeException e) {
                Listing previous = this.listings.getOrDefault(module, Listing.NONE);
                this.listings.put(module, new Listing(previous.entries(), previous.refreshedAt(), now, e.getMessage()));
                logger.warn("Could not list the terms of module {}, keeping the {} listed before: {}", module, previous.entries().size(), e.getMessage(), e);
            }
        });
        this.index = this.entries().collect(Collectors.toMap(TermEntry::term, entry -> entry, (first, other) -> first));
    }

    /**
     * @param type       the type of the terms, any when {@code null}
     * @param vocabulary the vocabulary of the terms, any when {@code null}
     * @param query      text the term as written or its name contains, ignoring case; any term when blank
     * @return the matching entries from {@code offset}, at most {@code limit}, by key in alphabetical order, ignoring
     *         case: those whose key or written form starts with the query first; with how many match in all
     */
    public TermPage search(Class<? extends Term> type, Vocabulary vocabulary, String query, int offset, int limit)
    {
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<TermEntry> matching = this.entries()
            .filter(entry -> type == null || type.isInstance(entry.term()))
            .filter(entry -> vocabulary == null || entry.term().vocabulary().equals(vocabulary))
            .filter(entry -> matches(entry, needle))
            .sorted(Comparator.<TermEntry, Boolean>comparing(entry -> !startsWith(entry.term(), needle)).thenComparing(ALPHABETICAL))
            .toList();
        return new TermPage(
            matching.size(),
            matching.stream().skip(offset).limit(limit).toList()
        );
    }

    /**
     * @return the entry of {@code term}, empty when no referential lists it
     */
    public Optional<TermEntry> entry(Term term)
    {
        return Optional.ofNullable(this.index.get(term));
    }

    /**
     * @return the vocabulary of each module declaring one, with what its last listing got: those listing the most terms
     *         first
     */
    public List<VocabularyState> vocabularies()
    {
        return this.referentials.entrySet().stream()
            .map(declared -> {
                Listing listing = this.listings.getOrDefault(declared.getKey(), Listing.NONE);
                Map<String, Long> counts = listing.entries().stream()
                    .map(entry -> TermFormat.of(entry.term().getClass()))
                    .flatMap(Optional::stream)
                    .collect(Collectors.groupingBy(TermFormat::format, LinkedHashMap::new, Collectors.counting()));
                return new VocabularyState(
                    declared.getValue().vocabulary(),
                    declared.getKey(),
                    listing.entries().size(),
                    counts,
                    listing.refreshedAt(),
                    listing.failedAt(),
                    listing.error()
                );
            })
            .sorted(Comparator.comparingLong(VocabularyState::total).reversed())
            .toList();
    }

    /* A referential failing to close must not prevent closing the others */
    @Override
    @SuppressWarnings("checkstyle:IllegalCatch")
    public void close()
    {
        for (Referential referential : this.referentials.values())
        {
            if (!(referential instanceof AutoCloseable closeable))
                continue;

            try {
                closeable.close();
            }
            catch (Exception e) {
                logger.error("Could not close the referential of vocabulary {}: {}", referential.vocabulary(), e.getMessage(), e);
            }
        }
    }

    private Stream<TermEntry> entries()
    {
        return this.referentials.keySet().stream()
            .flatMap(module -> this.listings.getOrDefault(module, Listing.NONE).entries().stream());
    }

    private static boolean matches(TermEntry entry, String needle)
    {
        return entry.term().value().toLowerCase(Locale.ROOT).contains(needle)
            || (entry.name() != null && entry.name().toLowerCase(Locale.ROOT).contains(needle));
    }

    private static boolean startsWith(Term term, String needle)
    {
        return term.key().toLowerCase(Locale.ROOT).startsWith(needle) || term.value().toLowerCase(Locale.ROOT).startsWith(needle);
    }

    /**
     * What a referential's last listing got.
     *
     * @param entries     as last listed successfully, none before
     * @param refreshedAt when they were, null before
     * @param failedAt    when the latest listing failed, null when it succeeded
     * @param error       why it failed, null when it succeeded
     */
    private record Listing(
        List<TermEntry> entries,
        Instant refreshedAt,
        Instant failedAt,
        String error
    ) {
        static final Listing NONE = new Listing(List.of(), null, null, null);

        Listing
        {
            Objects.requireNonNull(entries, "entries cannot be null");
        }
    }
}
