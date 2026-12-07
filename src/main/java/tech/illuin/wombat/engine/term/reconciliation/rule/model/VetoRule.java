package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.UnionGuard.Verdict;
import tech.illuin.wombat.engine.term.reconciliation.result.Flag.Severity;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * V1: terms of one snapshot whose metadata disagree are never joined (D16). A model's snapshots may differ in open
 * weights, modalities or size (Mistral Large 2 and 3): across snapshots they join, and the difference is flagged.
 */
public final class VetoRule implements TermRule
{
    private final boolean acrossSnapshots;

    private static final RuleInfo INFO = new RuleInfo("V1", Stage.GUARD, "Vetoes",
        "Terms of one snapshot whose metadata disagree are never joined: modalities, architecture, open weights, "
            + "parameter counts beyond the tolerance. Terms of different snapshots join, the difference flagged.");

    public VetoRule()
    {
        this(false);
    }

    /**
     * @param acrossSnapshots whether vetoes also refuse terms of different snapshots
     */
    public VetoRule(boolean acrossSnapshots)
    {
        this.acrossSnapshots = acrossSnapshots;
    }

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public Map<String, Object> settings()
    {
        return Map.of("across-snapshots", this.acrossSnapshots);
    }

    @Override
    public void apply(RunContext context)
    {
        ModelState state = context.state(ModelState.class);
        Set<List<String>> flagged = new HashSet<>();
        context.guards.add((xs, ys, label) -> {
            Runnable across = null;
            for (Candidate x : xs)
            {
                for (Candidate y : ys)
                {
                    Optional<String> veto = state.evidence.veto(x, y);
                    if (veto.isEmpty())
                        continue;
                    List<String> pair = x.term().compareTo(y.term()) < 0 ? List.of(x.term(), y.term()) : List.of(y.term(), x.term());
                    if (!this.acrossSnapshots && !state.key(x).sameSnapshot(state.key(y)))
                    {
                        if (across == null)
                            across = () -> context.flag(INFO.id(), "Snapshots differ", Severity.INFO, label + " joined snapshots that differ: " + veto.get(), List.of(x.term(), y.term()), List.of());
                        continue;
                    }
                    if (flagged.add(pair))
                        context.flag(INFO.id(), "Veto", Severity.WARN, label + " refused: " + veto.get(), List.of(x.term(), y.term()), List.of());
                    return Verdict.REFUSE;
                }
            }
            return across == null ? Verdict.ALLOW : Verdict.allow(across);
        });
    }
}
