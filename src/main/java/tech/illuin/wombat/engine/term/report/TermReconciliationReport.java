package tech.illuin.wombat.engine.term.report;

import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.engine.term.TermFormat;
import tech.illuin.wombat.engine.term.persistence.TermLinkEntity;
import tech.illuin.wombat.engine.term.persistence.TermLinkRepository;
import tech.illuin.wombat.engine.term.persistence.TermReconciliationEntity;
import tech.illuin.wombat.engine.term.persistence.TermReconciliationRepository.CoveragePage;
import tech.illuin.wombat.engine.term.persistence.TermReconciliationRepository;
import tech.illuin.wombat.engine.term.persistence.TermRepository;
import tech.illuin.wombat.engine.term.reconciliation.result.Flag;
import tech.illuin.wombat.engine.term.reconciliation.result.RuleTrace;
import tech.illuin.wombat.engine.term.reconciliation.run.Coverage.Category;
import tech.illuin.wombat.engine.term.reconciliation.run.Coverage;
import tech.illuin.wombat.engine.term.report.GraphResponse.GraphEdge;
import tech.illuin.wombat.engine.term.report.GraphResponse.GraphNode;
import tech.illuin.wombat.engine.term.report.ReconciliationResponse.Pipeline;
import tech.illuin.wombat.engine.term.report.ReconciliationResponse.Rule;
import tech.illuin.wombat.engine.term.report.RuleTermsResponse.Target;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The reconciliation report (term-reconciliation-report D1): what the latest run did, read from what it kept, and how
 * the links leave each vocabulary, read from the links. Every figure is computed here, the webui lays them out.
 * <p>
 * shortcut: a rule's terms and the flags are read from the run's JSON on each call, a few MB at most; keep them in rows
 * if the report gets slow.
 */
public class TermReconciliationReport
{
    private final TermRepository terms;
    private final TermLinkRepository links;
    private final TermReconciliationRepository runs;

    public TermReconciliationReport(TermRepository terms, TermLinkRepository links, TermReconciliationRepository runs)
    {
        this.terms = terms;
        this.links = links;
        this.runs = runs;
    }

    /**
     * @return the latest run: its figures and the rules of each format stage by stage, in the order they ran, with what each applied
     *         to; empty before any run
     */
    public Optional<ReconciliationResponse> latest()
    {
        return this.runs.latest().map(run -> {
            Map<String, List<RuleTrace>> rules = this.runs.rules(run);
            List<Pipeline> pipelines = rules.entrySet().stream()
                .map(format -> Pipeline.of(format.getKey(), format.getValue()))
                .toList();
            return new ReconciliationResponse(RunResponse.of(run, this.runs.kpis(run)), pipelines);
        });
    }

    /**
     * @return a page of the terms and anchors the rule {@code id} applied to in the latest run, each with what it said;
     *         empty when no run has a rule of that id
     */
    public Optional<RuleTermsResponse> rule(TermFormat format, String id, int offset, int limit)
    {
        return this.runs.latest()
            .flatMap(run -> this.runs.rules(run).getOrDefault(format.format(), List.of()).stream().filter(trace -> trace.info().id().equals(id)).findFirst())
            .map(trace -> new RuleTermsResponse(
                Rule.of(trace),
                trace.targets().size(),
                trace.targets().entrySet().stream().skip(offset).limit(limit).map(target -> new Target(target.getKey(), target.getValue())).toList()
            ));
    }

    /**
     * @return the categories of what the rules of the latest run flagged, the terms they left unlinked among them, in the
     *         order they first did, each with its highest severity and how many flags it holds; empty before any run
     */
    public Optional<List<FlagsResponse.Category>> flagCategories(TermFormat format)
    {
        return this.runs.latest().map(run -> this.runs.flags(run).getOrDefault(format.format(), List.of()).stream()
            .collect(Collectors.groupingBy(Flag::category, LinkedHashMap::new, Collectors.toList()))
            .entrySet()
            .stream()
            .map(category -> new FlagsResponse.Category(
                category.getKey(),
                category.getValue().stream().map(Flag::severity).max(Comparator.naturalOrder()).orElseThrow(),
                category.getValue().size()
            ))
            .toList());
    }

    /**
     * @param category the category of the flags, null for all of them
     * @return a page of what the rules of the latest run flagged, in the order they did; empty before any run
     */
    public Optional<FlagsResponse> flags(TermFormat format, String category, int offset, int limit)
    {
        return this.runs.latest().map(run -> {
            List<Flag> flags = this.runs.flags(run).getOrDefault(format.format(), List.of()).stream()
                .filter(flag -> category == null || flag.category().equals(category))
                .toList();
            return new FlagsResponse(flags.size(), flags.stream().skip(offset).limit(limit).toList());
        });
    }

    /**
     * @return how the listed terms of each vocabulary resolve
     */
    public List<Coverage> coverage(TermFormat format)
    {
        return this.runs.coverage(format);
    }

    /**
     * @return a page of the listed terms of {@code vocabulary} a coverage figure counts
     */
    public CoveragePage covered(TermFormat format, Vocabulary vocabulary, Category category, int offset, int limit)
    {
        return this.runs.covered(format, vocabulary, category, offset, limit);
    }

    /**
     * @return the graph of the top anchor {@code term} belongs to: the anchor, its variant anchors, their listed terms
     *         and links, with the latest run's flags about them; empty when the term matches no wombat term
     */
    public Optional<GraphResponse> graph(TermFormat format, String term)
    {
        Optional<String> head = this.wombat(format, term)
            ? Optional.of(this.live(format, term))
            : this.links.link(format, term).map(link -> this.live(format, link.head));
        if (head.isEmpty() || this.terms.entry(format, head.get()).isEmpty())
            return Optional.empty();
        String top = this.links.link(format, head.get()).filter(link -> this.wombat(format, link.head)).map(link -> link.head).orElse(head.get());

        List<TermLinkEntity> edges = new ArrayList<>(this.links.members(format, top));
        for (TermLinkEntity edge : List.copyOf(edges))
        {
            if (this.wombat(format, edge.term))
                edges.addAll(this.links.members(format, edge.term));
        }
        Set<String> names = new LinkedHashSet<>(List.of(top));
        edges.forEach(edge -> names.add(edge.term));
        Map<String, TermEntry> listed = this.terms.entries(format, names);
        List<GraphNode> nodes = names.stream().filter(listed::containsKey).map(name -> GraphNode.of(listed.get(name))).toList();
        List<GraphEdge> kept = edges.stream().filter(edge -> listed.containsKey(edge.term)).map(GraphEdge::of).toList();

        Set<String> keys = new LinkedHashSet<>();
        nodes.stream().filter(GraphNode::anchor).forEach(node -> keys.add(node.key()));
        List<Flag> flags = this.runs.latest()
            .map(run -> this.runs.flags(run).getOrDefault(format.format(), List.of()).stream()
                .filter(flag -> flag.anchors().stream().anyMatch(keys::contains) || flag.terms().stream().anyMatch(listed::containsKey))
                .toList())
            .orElse(List.of());
        return Optional.of(new GraphResponse(top, nodes, kept, flags));
    }

    /**
     * @return a page of the runs, latest first, with their figures
     */
    public HistoryResponse history(int offset, int limit)
    {
        List<TermReconciliationEntity> runs = this.runs.history(offset, limit);
        return new HistoryResponse(this.runs.runs(), runs.stream().map(run -> RunResponse.of(run, this.runs.kpis(run))).toList());
    }

    /* a retired wombat term is followed to its successor */
    private String live(TermFormat format, String head)
    {
        return this.links.successor(format, head).orElse(head);
    }

    private boolean wombat(TermFormat format, String term)
    {
        return format.read(term).vocabulary().equals(Vocabulary.WOMBAT);
    }

}
