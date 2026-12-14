package tech.illuin.wombat.engine.term;

import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.VariantRelation;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.engine.term.persistence.TermEntity;
import tech.illuin.wombat.engine.term.persistence.TermLinkEntity;
import tech.illuin.wombat.engine.term.persistence.TermLinkRepository;
import tech.illuin.wombat.engine.term.persistence.TermRepository;
import tech.illuin.wombat.engine.term.reconciliation.tools.ModelKeyParser;
import tech.illuin.wombat.engine.term.reconciliation.tools.ProviderKeys;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The links around one term, read from the database: its head, the head's terms, and the anchors one link away (D11).
 * It holds nothing between calls.
 * <p>
 * shortcut: a few queries per resolution, no cache; add one if evaluations show it.
 */
public class TermGraph
{
    private final TermRepository terms;
    private final TermLinkRepository links;
    private final ModelKeyParser keys;
    private final ProviderKeys providers;

    public TermGraph(TermRepository terms, TermLinkRepository links, ModelKeyParser keys, ProviderKeys providers)
    {
        this.terms = terms;
        this.links = links;
        this.keys = keys;
        this.providers = providers;
    }

    /**
     * @return the links around {@code term}, empty when it has none: a listed term no rule linked, or a term matching
     *         nothing (D10)
     */
    public Optional<Neighbourhood> around(Term term)
    {
        Optional<TermFormat> format = TermFormat.of(term.getClass());
        if (format.isEmpty())
            return Optional.empty();
        return this.start(format.get(), term).map(start -> this.around(format.get(), start));
    }

    /* where resolution starts: the term's own link, the head itself for a wombat term, or what its key matches (D10) */
    private Optional<Start> start(TermFormat format, Term term)
    {
        if (term.vocabulary().equals(Vocabulary.WOMBAT))
            return this.head(format, term.value()).or(() -> this.head(format, this.normalised(format, term.key())));

        Optional<TermLinkEntity> link = this.links.link(format, term.value());
        if (link.isPresent())
        {
            TermEntry entry = this.terms.entries(format, List.of(term.value())).getOrDefault(term.value(), TermEntry.of(term));
            return Optional.of(new Start(entry, this.live(format, link.get().head), new Member(entry, link.get().kind.equals("same"), relation(link.get().relation))));
        }
        if (this.terms.findByIdOptional(new TermEntity.Key(format.format(), term.value())).isPresent())
            return Optional.empty();

        /* a term no catalog lists, e.g. an Anthropic model id: a wombat key first, then the terms of one head */
        List<TermEntry> matches = this.terms.byKey(format, term.key());
        if (matches.isEmpty())
            return Optional.empty();
        if (matches.getFirst().term().vocabulary().equals(Vocabulary.WOMBAT))
            return this.head(format, matches.getFirst().term().value());
        List<Start> linked = new ArrayList<>();
        for (TermEntry match : matches)
        {
            this.links.link(format, match.term().value()).ifPresent(
                found -> linked.add(
                    new Start(match, this.live(format, found.head),
                    new Member(match, found.kind.equals("same"), relation(found.relation)))
                )
            );
        }
        if (linked.isEmpty() || linked.stream().map(Start::head).distinct().count() != 1)
            return Optional.empty();
        return linked.stream().filter(start -> start.own().same()).findFirst().or(() -> Optional.of(linked.getFirst()));
    }

    private Optional<Start> head(TermFormat format, String term)
    {
        String live = this.live(format, term);
        return this.terms.entry(format, live).map(entry -> new Start(entry, live, null));
    }

    /* a retired wombat term is followed to its successor */
    private String live(TermFormat format, String head)
    {
        return this.links.successor(format, head).orElse(head);
    }

    /* a wombat term that names no head, normalised as the rules group its format: google_genai as google */
    private String normalised(TermFormat format, String key)
    {
        return Vocabulary.WOMBAT.prefix() + ":" + (format == TermFormat.MODEL_PROVIDER_ID ? this.providers.of(key) : this.keys.written(key));
    }

    private Neighbourhood around(TermFormat format, Start start)
    {
        List<TermLinkEntity> linked = this.links.members(format, start.head());
        List<TermLinkEntity> terms = linked.stream().filter(link -> !this.wombat(format, link.term)).toList();
        List<TermLinkEntity> snapshots = linked.stream().filter(link -> this.wombat(format, link.term) && VariantRelation.SNAPSHOT.key().equals(link.relation)).toList();
        Optional<Side> parent = this.links.link(format, start.head())
            .filter(link -> this.wombat(format, link.head))
            .map(link -> this.side(format, link.head, relation(link.relation)));

        return new Neighbourhood(
            start.entry(),
            this.terms.entry(format, start.head()).orElse(null),
            start.own(),
            this.members(format, terms),
            parent,
            snapshots.stream().map(link -> this.side(format, link.term, VariantRelation.SNAPSHOT)).toList()
        );
    }

    private Side side(TermFormat format, String anchor, VariantRelation relation)
    {
        List<TermLinkEntity> linked = this.links.members(format, anchor).stream().filter(link -> !this.wombat(format, link.term)).toList();
        return new Side(this.terms.entry(format, anchor).orElse(TermEntry.of(format.read(anchor))), relation, this.members(format, linked));
    }

    /* the listed terms of the links, unlisted ones skipped */
    private List<Member> members(TermFormat format, List<TermLinkEntity> linked)
    {
        Map<String, TermEntry> listed = this.terms.entries(format, linked.stream().map(link -> link.term).toList());
        return linked.stream()
            .filter(link -> listed.containsKey(link.term))
            .map(link -> new Member(listed.get(link.term), link.kind.equals("same"), relation(link.relation)))
            .toList();
    }

    /* a link's relation as stored, none for the same thing */
    private static VariantRelation relation(String stored)
    {
        return stored == null ? null : VariantRelation.of(stored);
    }

    private boolean wombat(TermFormat format, String term)
    {
        return format.read(term).vocabulary().equals(Vocabulary.WOMBAT);
    }

    private record Start(TermEntry entry, String head, Member own) {}

    /**
     * @param entry    a listed term
     * @param same     whether it is the same as its anchor, else a variant of it
     * @param relation a variant's relation, null for the same thing
     */
    public record Member(TermEntry entry, boolean same, VariantRelation relation) {}

    /**
     * An anchor one link from the head.
     *
     * @param anchor   its wombat term
     * @param relation the relation between it and the head, e.g. {@code snapshot}
     * @param members  its listed terms
     */
    public record Side(TermEntry anchor, VariantRelation relation, List<Member> members) {}

    /**
     * @param start     the term resolution starts from: the one asked about, or the one its key matched (D10)
     * @param head      the wombat term the start links to, or the start itself when it is one; null when unlisted
     * @param own       the start's link, null when the start is the head
     * @param members   the head's listed terms
     * @param parent    the anchor the head is a variant of, empty for a top anchor
     * @param snapshots the head's snapshot anchors
     */
    public record Neighbourhood(
        TermEntry start,
        TermEntry head,
        Member own,
        List<Member> members,
        Optional<Side> parent,
        List<Side> snapshots
    ) {}
}
