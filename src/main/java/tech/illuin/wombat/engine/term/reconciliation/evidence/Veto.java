package tech.illuin.wombat.engine.term.reconciliation.evidence;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;

import java.util.Optional;
import java.util.function.Function;

/**
 * A reason two terms cannot name one model, read from what both say (D16): the rules never join them, and resolution
 * never approximates one by the other.
 */
@FunctionalInterface
public interface Veto
{
    /**
     * @return why {@code a} and {@code b} differ, e.g. {@code architecture: dense ≠ moe}; empty when nothing says so
     */
    Optional<String> refuse(Candidate a, Candidate b);

    /**
     * @return a veto refusing two terms whose texts for {@code key}, both given, differ
     */
    static Veto differing(String key, Function<Candidate, Optional<String>> read)
    {
        return (a, b) -> {
            Optional<String> x = read.apply(a);
            Optional<String> y = read.apply(b);
            return x.isPresent() && y.isPresent() && !x.get().equals(y.get()) ? Optional.of(key + ": " + x.get() + " ≠ " + y.get()) : Optional.empty();
        };
    }
}
