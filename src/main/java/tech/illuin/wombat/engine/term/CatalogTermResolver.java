package tech.illuin.wombat.engine.term;

import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.TermResolution;
import tech.illuin.wombat.core.term.TermResolver;
import tech.illuin.wombat.core.term.Vocabulary;

import java.util.Optional;
import java.util.function.Supplier;

/**
 * The term resolver handed to the modules: it translates as {@link TermResolver#DIRECT} does, and gives the entries the
 * {@link TermCatalog} holds. The catalog is looked up on use, since it is built with the services this resolver is part of.
 */
public class CatalogTermResolver implements TermResolver
{
    private final Supplier<TermCatalog> catalog;

    public CatalogTermResolver(Supplier<TermCatalog> catalog)
    {
        this.catalog = catalog;
    }

    @Override
    public Optional<TermResolution> resolve(Term term, Vocabulary target)
    {
        return DIRECT.resolve(term, target);
    }

    @Override
    public Optional<TermEntry> entry(Term term)
    {
        return this.catalog.get().entry(term);
    }
}
