package tech.illuin.wombat.engine.term.reconciliation.evidence;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.tools.Copies;
import tech.illuin.wombat.engine.term.reconciliation.tools.Facts;
import tech.illuin.wombat.engine.term.reconciliation.tools.ModelKey.KeyDate;
import tech.illuin.wombat.engine.term.reconciliation.tools.ModelKey;
import tech.illuin.wombat.engine.term.reconciliation.tools.ModelKeyParser;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * What the metadata of two terms says of them (D16): a composite of {@link Veto}es, the first refusing one giving the
 * reason, and of {@link Corroboration}s.
 */
public final class TermEvidence
{
    private final List<Veto> vetoes;
    private final List<Corroboration> corroborations;

    /**
     * @param vetoes         in the order they are asked
     * @param corroborations in the order they are named
     */
    /** The glossary's vetoes and corroborations: pdf aside, parameter counts within 30 %, release dates within 7 days */
    public static final TermEvidence DEFAULT = of(Set.of("pdf"), 0.3, quantized(Copies.DEFAULT.quantized()), 7, ModelKeyParser.DEFAULT);

    public TermEvidence(List<Veto> vetoes, List<Corroboration> corroborations)
    {
        this.vetoes = List.copyOf(vetoes);
        this.corroborations = List.copyOf(corroborations);
    }

    /**
     * @param ignoredModalities modalities left out when comparing: pdf is an API feature, not a model one
     * @param tolerance         how far apart two parameter counts may be, as a fraction
     * @param quantized         whether a term is a quantized copy, whose parameter count says little
     * @param days              how many days apart two release dates may be and still agree
     * @param keys              how model keys read, for a release date a key gives
     * @return the vetoes and corroborations of the glossary's keys
     */
    public static TermEvidence of(Set<String> ignoredModalities, double tolerance, Predicate<Candidate> quantized, int days, ModelKeyParser keys)
    {
        return new TermEvidence(
            List.of(
                Veto.differing("output-modalities", term -> Facts.texts(term, "output-modalities", ignoredModalities)),
                Veto.differing("input-modalities", term -> Facts.texts(term, "input-modalities", ignoredModalities)),
                Veto.differing("architecture", term -> Facts.text(term, "architecture")),
                Veto.differing("open-weights", term -> Facts.flag(term, "open-weights").map(String::valueOf)),
                parameters(tolerance, quantized)
            ),
            List.of(releaseDate(days, keys), price(), equal("context-length"), equal("parameters"))
        );
    }

    /**
     * @return why the two terms cannot name one model, empty when nothing says so
     */
    public Optional<String> veto(Candidate a, Candidate b)
    {
        return this.vetoes.stream().map(veto -> veto.refuse(a, b)).flatMap(Optional::stream).findFirst();
    }

    /**
     * @return the keys the two terms agree on
     */
    public List<String> corroborations(Candidate a, Candidate b)
    {
        return this.corroborations.stream().filter(corroboration -> corroboration.agrees(a, b)).map(Corroboration::key).toList();
    }

    /* Parameter counts too far apart, unless one is a quantized copy */
    private static Veto parameters(double tolerance, Predicate<Candidate> quantized)
    {
        return (a, b) -> {
            Optional<Double> x = Facts.number(a, "parameters").filter(value -> value != 0);
            Optional<Double> y = Facts.number(b, "parameters").filter(value -> value != 0);
            if (x.isEmpty() || y.isEmpty() || quantized.test(a) || quantized.test(b))
                return Optional.empty();
            return Math.max(x.get(), y.get()) / Math.min(x.get(), y.get()) > 1 + tolerance
                ? Optional.of("parameters: " + Facts.count(x.get()) + " vs " + Facts.count(y.get()))
                : Optional.empty();
        };
    }

    /* Release dates, or the full dates their keys end with, a few days apart */
    private static Corroboration releaseDate(int days, ModelKeyParser keys)
    {
        return corroboration("release-date", (a, b) -> {
            Optional<String> x = released(a, keys);
            Optional<String> y = released(b, keys);
            if (x.isEmpty() || y.isEmpty())
                return false;
            try {
                return Math.abs(ChronoUnit.DAYS.between(LocalDate.parse(x.get()), LocalDate.parse(y.get()))) <= days;
            }
            catch (DateTimeParseException e) {
                /* a key's eight digits that are no date */
                return false;
            }
        });
    }

    /* Both list prices, given and equal */
    private static Corroboration price()
    {
        return corroboration("price", (a, b) -> Facts.usd(a, "input-price").isPresent()
            && Facts.usd(a, "input-price").equals(Facts.usd(b, "input-price"))
            && Facts.usd(a, "output-price").equals(Facts.usd(b, "output-price")));
    }

    private static Corroboration equal(String key)
    {
        return corroboration(key, (a, b) -> Facts.number(a, key).filter(value -> value != 0).isPresent() && Facts.number(a, key).equals(Facts.number(b, key)));
    }

    private static Optional<String> released(Candidate term, ModelKeyParser keys)
    {
        return Facts.day(term, "release-date").or(() -> Optional.of(keys.parse(term.key()))
            .map(ModelKey::date)
            .map(KeyDate::full)
            .map(full -> full.substring(0, 4) + "-" + full.substring(4, 6) + "-" + full.substring(6)));
    }

    private static Corroboration corroboration(String key, BiPredicate<Candidate, Candidate> agrees)
    {
        Objects.requireNonNull(key, "key cannot be null");
        return new Corroboration()
        {
            @Override
            public String key()
            {
                return key;
            }

            @Override
            public boolean agrees(Candidate a, Candidate b)
            {
                return agrees.test(a, b);
            }
        };
    }

    /** The pattern of a quantized copy's key, for {@link #of}'s {@code quantized} */
    public static Predicate<Candidate> quantized(Pattern copies)
    {
        return term -> Facts.text(term, "quantization").isPresent()
            || Facts.text(term, "base-model-relation").filter("quantized"::equals).isPresent()
            || copies.matcher(term.key()).find();
    }
}
