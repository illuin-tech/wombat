package tech.illuin.wombat.engine.term.reconciliation.run;

import tech.illuin.wombat.engine.term.reconciliation.result.Flag;
import tech.illuin.wombat.engine.term.reconciliation.result.RuleTrace;
import tech.illuin.wombat.engine.term.reconciliation.result.Unlinked;
import java.util.List;
import java.util.Map;

/**
 * What a run did, by format, as its report shows it: kept for the latest run only, but for the figures.
 *
 * @param rules    each rule with what it applied to, by format
 * @param flags    what the rules flagged, by format
 * @param unlinked the terms left unlinked, by format then reason
 * @param kpis     the figures of each format
 */
public record RunDetails(
    Map<String, List<RuleTrace>> rules,
    Map<String, List<Flag>> flags,
    Map<String, Map<String, List<Unlinked>>> unlinked,
    List<FormatKpis> kpis
) {}
