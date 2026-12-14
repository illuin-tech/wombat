package tech.illuin.wombat.engine.term.reconciliation.tools;

import tech.illuin.wombat.core.term.MetadataValue.Flag;
import tech.illuin.wombat.core.term.MetadataValue.Items;
import tech.illuin.wombat.core.term.MetadataValue.Numeric;
import tech.illuin.wombat.core.term.MetadataValue.NumericRange;
import tech.illuin.wombat.core.term.MetadataValue.Price;
import tech.illuin.wombat.core.term.MetadataValue.TermValue;
import tech.illuin.wombat.core.term.MetadataValue.Text;
import tech.illuin.wombat.core.term.MetadataValue.Timestamp;
import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.engine.term.reconciliation.Candidate;

import java.time.ZoneOffset;
import java.util.Collection;
import java.util.Currency;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * What a term's metadata says, read the way the rules compare it: each empty when the key is missing or of another type.
 */
public final class Facts
{
    private static final Currency USD = Currency.getInstance("USD");

    private Facts() {}

    public static Optional<String> text(Candidate term, String key)
    {
        return value(term, key).filter(Text.class::isInstance).map(value -> ((Text) value).value());
    }

    public static Optional<Boolean> flag(Candidate term, String key)
    {
        return value(term, key).filter(Flag.class::isInstance).map(value -> ((Flag) value).value());
    }

    /** A number, or a range's minimum */
    public static Optional<Double> number(Candidate term, String key)
    {
        return value(term, key).flatMap(value -> switch (value)
        {
            case Numeric numeric -> Optional.of(numeric.value().doubleValue());
            case NumericRange range -> Optional.of(range.min().doubleValue());
            default -> Optional.empty();
        });
    }

    /** A price in USD, the currency every catalog quotes */
    public static Optional<Double> usd(Candidate term, String key)
    {
        return value(term, key).filter(Price.class::isInstance).flatMap(value -> ((Price) value).money().amount(USD));
    }

    /** Another term, as written */
    public static Optional<String> term(Candidate term, String key)
    {
        return value(term, key).filter(TermValue.class::isInstance).map(value -> ((TermValue) value).term().value());
    }

    /** A timestamp's day, yyyy-MM-dd */
    public static Optional<String> day(Candidate term, String key)
    {
        return value(term, key).filter(Timestamp.class::isInstance).map(value -> ((Timestamp) value).value().atOffset(ZoneOffset.UTC).toLocalDate().toString());
    }

    /** A list of texts, sorted and joined by commas, those {@code ignored} left out */
    public static Optional<String> texts(Candidate term, String key, Collection<String> ignored)
    {
        return value(term, key).filter(Items.class::isInstance).map(value -> ((Items) value).items().stream()
            .filter(Text.class::isInstance)
            .map(item -> ((Text) item).value())
            .filter(item -> !ignored.contains(item))
            .sorted()
            .collect(Collectors.joining(",")));
    }

    /**
     * @return a count, as the report writes it: 8B, 1.5M, 128k
     */
    public static String count(double value)
    {
        if (value >= 1e9)
            return trim(value / 1e9) + "B";
        if (value >= 1e6)
            return trim(value / 1e6) + "M";
        if (value >= 1e3)
            return trim(value / 1e3) + "k";
        return trim(value);
    }

    private static Optional<MetadataValue> value(Candidate term, String key)
    {
        return Optional.ofNullable(term.entry().metadata().get(key));
    }

    private static String trim(double value)
    {
        double rounded = Math.round(value * 10) / 10d;
        return rounded == Math.rint(rounded) ? Long.toString((long) rounded) : Double.toString(rounded);
    }
}
