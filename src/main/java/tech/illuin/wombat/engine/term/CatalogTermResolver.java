package tech.illuin.wombat.engine.term;

import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.TermResolution.Match;
import tech.illuin.wombat.core.term.TermResolution;
import tech.illuin.wombat.core.term.TermResolver;
import tech.illuin.wombat.core.term.VariantRelation;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.engine.term.TermGraph.Member;
import tech.illuin.wombat.engine.term.TermGraph.Neighbourhood;
import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.evidence.TermEvidence;
import tech.illuin.wombat.engine.term.reconciliation.tools.Facts;
import tech.illuin.wombat.engine.term.reconciliation.tools.ModelKey.KeyDate;
import tech.illuin.wombat.engine.term.reconciliation.tools.ModelKeyParser;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * The term resolver handed to the modules: it translates through the links the reconciliation writes (D11), and gives
 * the entries the {@link TermCatalog} holds. The catalog is looked up on use, since it is built with the services this
 * resolver is part of.
 * <p>
 * Resolution follows {@code same} links, a translation, or crosses one other link, an approximation: from a model to its
 * latest snapshot, from a variant to its model, from a variant anchor to its parent. Never two. An approximation two
 * terms' metadata would veto is refused (C33): an anchor may hold releases that differ. A term no link resolves is
 * guessed as the one the target lists under its key, if any.
 */
public class CatalogTermResolver implements TermResolver
{
    private final Supplier<TermCatalog> catalog;
    private final TermGraph graph;
    private final ModelKeyParser keys;
    private final TermEvidence evidence;

    public CatalogTermResolver(Supplier<TermCatalog> catalog, TermGraph graph, ModelKeyParser keys, TermEvidence evidence)
    {
        this.catalog = catalog;
        this.graph = graph;
        this.keys = keys;
        this.evidence = evidence;
    }

    @Override
    public Optional<TermResolution> resolve(Term term, Vocabulary target)
    {
        if (term.vocabulary().equals(target))
            return Optional.of(new TermResolution(this.entry(term).orElseGet(() -> TermEntry.of(term)), Match.EXACT));
        return this.graph.around(term)
            .flatMap(around -> this.resolve(around, target))
            .or(() -> this.entry(term.in(target)).map(entry -> new TermResolution(entry, Match.GUESSED)));
    }

    @Override
    public Optional<TermEntry> entry(Term term)
    {
        return this.catalog.get().entry(term);
    }

    /**
     * The start, its {@code same} terms, then what is one link further, as {@link #resolve} reaches it. Approximations into
     * another vocabulary go through the approximation guard, as in {@link #resolve}.
     */
    @Override
    public Stream<TermResolution> neighbours(Term term)
    {
        Optional<Neighbourhood> found = this.graph.around(term);
        if (found.isEmpty())
            return TermResolver.super.neighbours(term);
        Neighbourhood around = found.get();
        List<TermResolution> neighbours = new ArrayList<>(List.of(new TermResolution(around.start(), Match.EXACT)));
        if (around.own() != null && !around.own().same())
        {
            neighbours.add(TermResolution.approximated(around.head(), around.own().relation()));
            around.members().stream()
                .filter(member -> member.same() && this.agree(List.of(around.start()), member.entry()))
                .forEach(member -> neighbours.add(TermResolution.approximated(member.entry(), around.own().relation())));
            return neighbours.stream();
        }

        List<TermEntry> model = around.members().stream().filter(Member::same).map(Member::entry).toList();
        if (around.own() != null)
            neighbours.add(new TermResolution(around.head(), Match.TRANSLATED));
        for (Member member : around.members())
        {
            if (member.entry().term().equals(around.start().term()))
                continue;
            if (member.same())
                neighbours.add(new TermResolution(member.entry(), Match.TRANSLATED));
            else if (this.agree(model, member.entry()))
                neighbours.add(TermResolution.approximated(member.entry(), member.relation()));
        }
        Stream.concat(around.parent().stream(), around.snapshots().stream()).forEach(side -> {
            neighbours.add(TermResolution.approximated(side.anchor(), side.relation()));
            side.members().stream()
                .filter(member -> member.same() && this.agree(model, member.entry()))
                .forEach(member -> neighbours.add(TermResolution.approximated(member.entry(), side.relation())));
        });
        return neighbours.stream();
    }

    private Optional<TermResolution> resolve(Neighbourhood around, Vocabulary target)
    {
        boolean variant = around.own() != null && !around.own().same();
        if (target.equals(Vocabulary.WOMBAT))
            return Optional.of(variant ? TermResolution.approximated(around.head(), around.own().relation()) : new TermResolution(around.head(), Match.TRANSLATED));

        List<TermEntry> model = around.members().stream().filter(Member::same).map(Member::entry).toList();
        if (variant)
        {
            return this.same(around.members(), target)
                .filter(found -> this.agree(List.of(around.start()), found))
                .map(found -> TermResolution.approximated(found, around.own().relation()));
        }

        Optional<TermEntry> translated = this.same(around.members(), target);
        if (translated.isPresent())
            return Optional.of(new TermResolution(translated.get(), Match.TRANSLATED));

        Optional<TermEntry> snapshot = this.latestSnapshot(around, target);
        if (snapshot.isPresent())
            return snapshot.filter(found -> this.agree(model, found)).map(found -> TermResolution.approximated(found, VariantRelation.SNAPSHOT));

        return around.parent().flatMap(
            parent -> this.same(parent.members(), target)
                .filter(found -> this.agree(model, found))
                .map(found -> TermResolution.approximated(found, parent.relation()))
        );
    }

    /* the same term in the vocabulary, a moving alias last: it names whichever snapshot is current */
    private Optional<TermEntry> same(List<Member> members, Vocabulary target)
    {
        return members.stream()
            .filter(member -> member.same() && member.entry().term().vocabulary().equals(target))
            .map(Member::entry)
            .min(Comparator.comparing((TermEntry entry) -> this.keys.parse(entry.term().key()).moving()));
    }

    /* the latest of the head's snapshots in the vocabulary, by the date of its key, else its release date */
    private Optional<TermEntry> latestSnapshot(Neighbourhood around, Vocabulary target)
    {
        Stream<TermEntry> anchored = around.snapshots().stream().flatMap(side -> side.members().stream()).filter(Member::same).map(Member::entry);
        Stream<TermEntry> dated = around.members().stream().filter(member -> member.relation() == VariantRelation.SNAPSHOT).map(Member::entry);
        return Stream.concat(anchored, dated)
            .filter(entry -> entry.term().vocabulary().equals(target))
            .max(Comparator.comparing(this::date));
    }

    private String date(TermEntry entry)
    {
        KeyDate date = this.keys.parse(entry.term().key()).date();
        if (date != null && date.full() != null)
            return date.full();
        return Facts.day(new Candidate(entry), "release-date").map(day -> day.replace("-", "")).orElse("");
    }

    /* the approximation guard: no term of the start's side vetoes the one found */
    private boolean agree(List<TermEntry> side, TermEntry found)
    {
        Candidate target = this.candidate(found);
        return side.stream().noneMatch(entry -> this.evidence.veto(this.candidate(entry), target).isPresent());
    }

    private Candidate candidate(TermEntry entry)
    {
        return new Candidate(entry);
    }
}
