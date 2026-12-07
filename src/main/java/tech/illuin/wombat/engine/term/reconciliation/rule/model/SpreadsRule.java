package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.result.Anchor;
import tech.illuin.wombat.engine.term.reconciliation.result.Flag.Severity;
import tech.illuin.wombat.engine.term.reconciliation.tools.Facts;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * C2: flags an anchor whose same terms span a context length twice apart, prices three times apart, or release dates
 * 60 days apart.
 */
public final class SpreadsRule implements TermRule
{
    private static final RuleInfo INFO = new RuleInfo("C2", Stage.CHECK, "Spreads",
        "Flags an anchor whose same terms span a context length 2 times apart, prices 3 times apart, or release dates 60 days apart.");

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public void apply(RunContext context)
    {
        for (Anchor anchor : context.anchors)
        {
            List<Candidate> same = context.same(anchor);
            spread(same, term -> Facts.number(term, "context-length"), 2).ifPresent(range ->
                context.flag(INFO.id(), "Context length spread", Severity.INFO, "context-length from " + Facts.count(range[0]) + " to " + Facts.count(range[1]), List.of(), List.of(anchor.key)));
            spread(same, term -> Facts.usd(term, "input-price"), 3).ifPresent(range ->
                context.flag(INFO.id(), "Price spread", Severity.INFO, "input-price from $" + range[0] + " to $" + range[1], List.of(), List.of(anchor.key)));
            List<String> days = same.stream().map(term -> Facts.day(term, "release-date")).flatMap(Optional::stream).sorted().toList();
            if (days.size() > 1 && ChronoUnit.DAYS.between(LocalDate.parse(days.getFirst()), LocalDate.parse(days.getLast())) > 60)
                context.flag(INFO.id(), "Release date spread", Severity.WARN, "release-date from " + days.getFirst() + " to " + days.getLast(), List.of(), List.of(anchor.key));
        }
    }

    private static Optional<double[]> spread(List<Candidate> terms, Function<Candidate, Optional<Double>> read, double factor)
    {
        List<Double> values = terms.stream().map(read).flatMap(Optional::stream).filter(value -> value > 0).toList();
        if (values.size() < 2)
            return Optional.empty();
        double min = values.stream().mapToDouble(Double::doubleValue).min().orElseThrow();
        double max = values.stream().mapToDouble(Double::doubleValue).max().orElseThrow();
        return max / min > factor ? Optional.of(new double[] {min, max}) : Optional.empty();
    }
}
