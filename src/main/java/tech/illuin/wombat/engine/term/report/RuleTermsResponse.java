package tech.illuin.wombat.engine.term.report;

import tech.illuin.wombat.engine.term.report.ReconciliationResponse.Rule;

import java.util.List;

/**
 * What a rule of the latest run applied to.
 *
 * @param rule    the rule
 * @param total   how many terms and anchors it applied to
 * @param targets the page asked for, in the order it applied
 */
public record RuleTermsResponse(Rule rule, long total, List<Target> targets)
{
    /**
     * @param target a term as written, or an anchor's key
     * @param why    what the rule said of it, empty when nothing
     */
    public record Target(String target, String why) {}
}
