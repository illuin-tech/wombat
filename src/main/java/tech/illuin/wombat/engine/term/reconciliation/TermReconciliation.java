package tech.illuin.wombat.engine.term.reconciliation;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.engine.term.TermFormat;
import tech.illuin.wombat.engine.term.persistence.TermLinkRepository.Applied;
import tech.illuin.wombat.engine.term.persistence.TermLinkRepository.LinkRow;
import tech.illuin.wombat.engine.term.persistence.TermLinkRepository;
import tech.illuin.wombat.engine.term.persistence.TermReconciliationEntity;
import tech.illuin.wombat.engine.term.persistence.TermReconciliationRepository;
import tech.illuin.wombat.engine.term.persistence.TermRepository;
import tech.illuin.wombat.engine.term.reconciliation.result.Anchor;
import tech.illuin.wombat.engine.term.reconciliation.result.Flag;
import tech.illuin.wombat.engine.term.reconciliation.result.FormatResult;
import tech.illuin.wombat.engine.term.reconciliation.result.Link;
import tech.illuin.wombat.engine.term.reconciliation.result.PlacedBy;
import tech.illuin.wombat.engine.term.reconciliation.result.RuleTrace;
import tech.illuin.wombat.engine.term.reconciliation.result.Unlinked;
import tech.illuin.wombat.engine.term.reconciliation.run.FormatKpis;
import tech.illuin.wombat.engine.term.reconciliation.run.RunDetails;
import tech.illuin.wombat.engine.term.reconciliation.tools.AnchorMetadata;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Reconciles the catalog's terms after each refresh (D13): under the lock replicas share, for each format the rules
 * cover, it runs the pipeline over every term ever listed (D17), and writes the wombat terms and links it gives.
 */
public class TermReconciliation
{
    private final TermReconciler reconciler;
    private final TermRepository terms;
    private final TermLinkRepository links;
    private final TermReconciliationRepository runs;
    private final String instanceId;
    private final Clock clock;

    /** How long a run may hold the lock: a node dying mid-run blocks the next ones no longer */
    public static final Duration LOCK = Duration.ofHours(1);

    private static final Logger logger = LoggerFactory.getLogger(TermReconciliation.class);

    public TermReconciliation(TermReconciler reconciler, TermRepository terms, TermLinkRepository links, TermReconciliationRepository runs, String instanceId)
    {
        this(reconciler, terms, links, runs, instanceId, Clock.systemUTC());
    }

    public TermReconciliation(
        TermReconciler reconciler,
        TermRepository terms,
        TermLinkRepository links,
        TermReconciliationRepository runs,
        String instanceId,
        Clock clock
    ) {
        this.reconciler = Objects.requireNonNull(reconciler, "reconciler cannot be null");
        this.terms = terms;
        this.links = links;
        this.runs = runs;
        this.instanceId = instanceId;
        this.clock = clock;
    }

    /**
     * Runs the reconciliation, unless another instance runs it.
     *
     * @return what it changed, empty when another instance holds the lock
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    public Optional<Applied> run()
    {
        Instant started = this.clock.instant();
        if (!this.links.claim(this.instanceId, started, started.plus(LOCK)))
        {
            logger.info("Another instance reconciles the terms, skipping");
            return Optional.empty();
        }
        TermReconciliationEntity run = new TermReconciliationEntity();
        run.startedAt = started;
        RunDetails details = null;
        try {
            Applied applied = Applied.NONE;
            Map<String, List<RuleTrace>> rules = new LinkedHashMap<>();
            Map<String, List<Flag>> flags = new LinkedHashMap<>();
            Map<String, Map<String, List<Unlinked>>> unlinked = new LinkedHashMap<>();
            List<FormatKpis> kpis = new ArrayList<>();
            for (TermFormat format : this.reconciler.pipelines().formats().stream().sorted().toList())
            {
                List<TermEntry> inputs = this.terms.inputs(format);
                FormatResult result = this.reconciler.reconcile(format, inputs);
                applied = applied.plus(this.write(format, inputs, result));
                rules.put(format.format(), result.traces());
                flags.put(format.format(), result.flags());
                unlinked.put(format.format(), result.unlinked());
                kpis.add(this.kpis(format, inputs, result));
            }
            details = new RunDetails(rules, flags, unlinked, kpis);
            run.added = applied.added();
            run.moved = applied.moved();
            run.dropped = applied.dropped();
            run.retired = applied.retired();
            logger.info("Reconciled the terms: {} link(s) added, {} moved, {} dropped, {} key(s) retired", applied.added(), applied.moved(), applied.dropped(), applied.retired());
            return Optional.of(applied);
        }
        catch (RuntimeException e) {
            run.error = e.getMessage();
            logger.error("Could not reconcile the terms: {}", e.getMessage(), e);
            return Optional.empty();
        }
        finally {
            run.finishedAt = this.clock.instant();
            this.runs.log(run, details);
            this.links.release(this.instanceId);
        }
    }

    /* the figures of a format, once its links are written */
    private FormatKpis kpis(TermFormat format, List<TermEntry> inputs, FormatResult result)
    {
        return FormatKpis.of(
            format.format(),
            inputs.size(),
            result.anchors().size(),
            result.anchors().stream().mapToLong(anchor -> anchor.children.size()).sum(),
            result.unlinked().values().stream().mapToLong(List::size).sum(),
            result.flags().size(),
            this.runs.coverage(format)
        );
    }

    private Applied write(TermFormat format, List<TermEntry> inputs, FormatResult result)
    {
        AnchorMetadata metadata = AnchorMetadata.of(format.glossary());
        Map<String, TermEntry> byTerm = new HashMap<>();
        inputs.forEach(entry -> byTerm.put(entry.term().value(), entry));

        List<TermEntry> anchors = new ArrayList<>();
        List<LinkRow> rows = new ArrayList<>();
        for (Anchor top : result.anchors())
        {
            String head = this.write(format, top, top.name, metadata, byTerm, anchors, rows);
            for (Anchor child : top.children)
            {
                String variant = this.write(format, child, top.name, metadata, byTerm, anchors, rows);
                rows.add(new LinkRow(variant, head, "variant", child.relation.key(), PlacedBy.write(List.of(new PlacedBy(child.rule, child.relation.key() + " anchor")))));
            }
        }
        return this.links.apply(format, anchors, rows, this.clock.instant());
    }

    /* an anchor's wombat term and the links of its terms; it returns the wombat term as written */
    private String write(TermFormat format, Anchor anchor, String name, AnchorMetadata metadata, Map<String, TermEntry> byTerm, List<TermEntry> anchors, List<LinkRow> rows)
    {
        TermEntry entry = new TermEntry(
            format.read(Vocabulary.WOMBAT.prefix() + ":" + anchor.key),
            name,
            metadata.aggregate(anchor.members.stream().filter(Link::same).map(link -> byTerm.get(link.term())).filter(Objects::nonNull).toList())
        );
        anchors.add(entry);
        String head = entry.term().value();
        for (Link link : anchor.members)
            rows.add(new LinkRow(link.term(), head, link.same() ? "same" : "variant", link.relation() == null ? null : link.relation().key(), reason(link)));
        return head;
    }

    /* the rule that joined the term to its group, then the one that placed it, as the review tool writes them */
    private static String reason(Link link)
    {
        PlacedBy placed = new PlacedBy(link.rule(), link.why());
        return PlacedBy.write(link.joinedBy() == null ? List.of(placed) : List.of(new PlacedBy(link.joinedBy(), link.joinedWhy()), placed));
    }
}
