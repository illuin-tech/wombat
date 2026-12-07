package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.core.term.VariantRelation;
import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.result.Anchor;
import tech.illuin.wombat.engine.term.reconciliation.result.Flag.Severity;
import tech.illuin.wombat.engine.term.reconciliation.result.Link.Kind;
import tech.illuin.wombat.engine.term.reconciliation.result.Link;
import tech.illuin.wombat.engine.term.reconciliation.tools.Facts;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * L6: a moving alias joins the anchor of the model another term's {@code provider-model-id} says it names today;
 * else the one anchor named like it, by its key or its undated terms, that it doesn't disagree with: a veto refuses it
 * only against both the anchor's undated terms and its latest snapshot, since an alias names whichever snapshot is
 * current (D7, C32); else, listed by several vocabularies, a moving anchor of its own, keyed as written.
 */
public final class MovingAliasLinkRule implements TermRule
{
    private final int minVocabularies;

    private static final RuleInfo INFO = new RuleInfo("L6", Stage.LINK, "Moving aliases",
        "A moving alias joins the anchor of the model another term's provider-model-id says it names today; else the "
            + "one anchor named like it that it doesn't disagree with, against both its undated terms and its latest "
            + "snapshot; else, listed by enough vocabularies, a moving anchor of its own.");

    /**
     * @param minVocabularies how many vocabularies list an alias for it to get an anchor of its own
     */
    public MovingAliasLinkRule(int minVocabularies)
    {
        this.minVocabularies = minVocabularies;
    }

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public Map<String, Object> settings()
    {
        return Map.of("min-vocabularies", this.minVocabularies);
    }

    @Override
    public void apply(RunContext context)
    {
        ModelState state = context.state(ModelState.class);
        Map<String, Candidate> current = new HashMap<>();
        for (Candidate term : context.roots)
            Facts.text(term, "provider-model-id").filter(state.keys::moving).ifPresent(id -> current.put(id.toLowerCase(Locale.ROOT), term));
        Map<String, Anchor> anchorOf = new HashMap<>();
        Map<String, Set<Anchor>> undated = new HashMap<>();
        for (Anchor anchor : context.anchors)
        {
            anchor.allLinks().forEach(link -> anchorOf.put(link.term(), anchor));
            for (Candidate term : context.same(anchor))
                if (state.key(term).date() == null)
                    undated.computeIfAbsent(state.key(term).norm(), norm -> new LinkedHashSet<>()).add(anchor);
        }
        Map<String, List<Candidate>> byNorm = state.movers.stream()
            .sorted(Comparator.comparing(Candidate::vocabulary).thenComparing(Candidate::key))
            .collect(Collectors.groupingBy(term -> state.key(term).norm(), LinkedHashMap::new, Collectors.toList()));
        for (Map.Entry<String, List<Candidate>> aliases : byNorm.entrySet())
            this.link(context, aliases.getKey(), aliases.getValue(), current, anchorOf, undated);
    }

    private void link(RunContext context, String norm, List<Candidate> aliases, Map<String, Candidate> current, Map<String, Anchor> anchorOf, Map<String, Set<Anchor>> undated)
    {
        ModelState state = context.state(ModelState.class);
        Optional<Candidate> declared = aliases.stream().map(term -> current.get(lastSegment(term.key()).toLowerCase(Locale.ROOT))).filter(Objects::nonNull).findFirst();
        Optional<Anchor> named = declared.map(term -> anchorOf.get(term.term()));
        if (named.isPresent())
        {
            for (Candidate term : aliases)
                named.get().members.add(context.link(INFO.id(), term.term(), Kind.SAME, "today " + declared.get().term() + " (provider-model-id)", null));
            return;
        }
        Set<Anchor> candidates = new LinkedHashSet<>(undated.getOrDefault(norm, Set.of()));
        context.anchors.stream().filter(anchor -> state.keys.parse(anchor.key).norm().equals(norm)).forEach(candidates::add);
        List<Anchor> fit = candidates.stream()
            .filter(anchor -> aliases.stream().allMatch(term -> fits(context, term, context.same(anchor)) || fits(context, term, latestSame(context, anchor))))
            .toList();
        List<String> newer = context.anchors.stream()
            .filter(anchor -> state.keys.parse(anchor.key).norm().equals(norm) && state.keys.parse(anchor.key).date() != null)
            .map(anchor -> anchor.key)
            .toList();
        List<String> terms = aliases.stream().map(Candidate::term).toList();
        if (fit.size() == 1)
        {
            for (Candidate term : aliases)
                fit.getFirst().members.add(context.link(INFO.id(), term.term(), Kind.SAME, "its undated model", null));
            if (!newer.isEmpty())
                context.flag(INFO.id(), "Moving alias, ambiguous", Severity.WARN,
                    "read as " + fit.getFirst().key + ", but " + String.join(", ", newer) + " shares its name: the alias may name the newer one", terms, List.of(fit.getFirst().key));
        }
        else if (RunContext.vocabularies(aliases) >= this.minVocabularies)
        {
            Anchor own = new Anchor(RunContext.mostCommon(aliases.stream().map(term -> state.keys.written(term.key())).toList()), context.name(aliases), null);
            for (Candidate term : aliases)
                own.members.add(context.link(INFO.id(), term.term(), Kind.SAME, "a moving anchor", null));
            context.anchors.add(own);
            if (fit.size() > 1 || !newer.isEmpty())
            {
                List<String> sharing = new ArrayList<>(fit.stream().map(anchor -> anchor.key).toList());
                sharing.addAll(newer);
                context.flag(INFO.id(), "Moving alias, ambiguous", Severity.WARN, String.join(", ", sharing) + " share its name: a moving anchor of its own", terms, List.of(own.key));
            }
        }
        else if (fit.size() > 1)
            context.flag(INFO.id(), "Moving alias, ambiguous", Severity.INFO,
                fit.stream().map(anchor -> anchor.key).collect(Collectors.joining(", ")) + " share its name: left unlinked", terms, List.of());
    }

    /* an alias names today's snapshot: the same terms of the latest snapshot anchor, else the anchor's own */
    private static List<Candidate> latestSame(RunContext context, Anchor anchor)
    {
        return anchor.children.stream()
            .filter(child -> child.relation == VariantRelation.SNAPSHOT)
            .max(Comparator.comparing((Anchor child) -> child.key))
            .map(child -> child.members.stream().filter(Link::same).map(link -> context.byTerm.get(link.term())).toList())
            .orElseGet(() -> context.same(anchor));
    }

    private static boolean fits(RunContext context, Candidate term, List<Candidate> terms)
    {
        ModelState state = context.state(ModelState.class);
        return terms.stream().allMatch(other -> state.evidence.veto(term, other).isEmpty());
    }

    private static String lastSegment(String key)
    {
        return key.substring(key.lastIndexOf('/') + 1);
    }
}
