package tech.illuin.wombat.engine.term;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.module.WombatServices;
import tech.illuin.wombat.core.term.Referential;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.Vocabulary;

import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The terms the modules know, as their referentials last listed them: listing may call a module's system, so requests
 * read what the last {@link #refresh()} got rather than waiting for it.
 */
public class TermCatalog implements AutoCloseable
{
    /* By module name, in the order of the modules */
    private final Map<String, Referential> referentials;
    private final Map<String, List<Term>> terms;

    private static final Logger logger = LoggerFactory.getLogger(TermCatalog.class);

    public TermCatalog(Map<String, Referential> referentials)
    {
        this.referentials = Collections.unmodifiableMap(new LinkedHashMap<>(referentials));
        this.terms = new ConcurrentHashMap<>();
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
     * Lists the terms of every referential again. One failing keeps the terms it listed last time.
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    public void refresh()
    {
        this.referentials.forEach((module, referential) -> {
            try {
                List<Term> listed = List.copyOf(referential.terms());
                this.terms.put(module, listed);
                logger.info("Listed {} term(s) of vocabulary {} from module {}", listed.size(), referential.vocabulary(), module);
            }
            catch (RuntimeException e) {
                logger.warn("Could not list the terms of module {}, keeping the {} listed before: {}", module, this.terms.getOrDefault(module, List.of()).size(), e.getMessage(), e);
            }
        });
    }

    /**
     * @return the terms of {@code type} whose written form contains {@code query}, ignoring case: those whose key or
     *         written form starts with it first, then in the order the modules listed them; at most {@code limit}
     */
    public List<Term> search(Class<? extends Term> type, String query, int limit)
    {
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        return this.referentials.keySet().stream()
            .flatMap(module -> this.terms.getOrDefault(module, List.of()).stream())
            .filter(type::isInstance)
            .filter(term -> term.value().toLowerCase(Locale.ROOT).contains(needle))
            .sorted(Comparator.comparing(term -> !startsWith(term, needle)))
            .limit(limit)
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

    private static boolean startsWith(Term term, String needle)
    {
        return term.key().toLowerCase(Locale.ROOT).startsWith(needle) || term.value().toLowerCase(Locale.ROOT).startsWith(needle);
    }
}
