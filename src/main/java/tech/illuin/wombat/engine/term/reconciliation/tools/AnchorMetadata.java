package tech.illuin.wombat.engine.term.reconciliation.tools;

import tech.illuin.wombat.core.term.MetadataValue.Numeric;
import tech.illuin.wombat.core.term.MetadataValue.NumericRange;
import tech.illuin.wombat.core.term.MetadataValue.Timestamp;
import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.glossary.Glossary.Chapter;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * An anchor's metadata, from its same terms' (D19): for each glossary key they give, the value they agree on, the most
 * common one when they are close; for numbers they differ on, a range; any other value they differ on is left out,
 * prices included, which offerings set. Identity keys are left out: they name one term, not the model.
 */
public final class AnchorMetadata
{
    private final List<String> keys;
    private final Set<String> identity;
    private final double closeness;
    private final Duration days;

    /** The keys naming one term of a model, which an anchor doesn't take */
    public static final Set<String> IDENTITY = Set.of(
        "provider-id", "provider-model-id", "huggingface-id", "base-model", "base-model-relation", "quantization", "moving", "router"
    );

    /**
     * @param keys      the glossary keys of the format, in its order
     * @param identity  the keys that name one term, e.g. {@code provider-model-id}
     * @param closeness how far apart two numbers may be and agree, as a fraction of the largest
     * @param days      how far apart two timestamps may be and agree
     */
    public AnchorMetadata(List<String> keys, Set<String> identity, double closeness, Duration days)
    {
        this.keys = List.copyOf(keys);
        this.identity = Set.copyOf(identity);
        this.closeness = closeness;
        this.days = days;
    }

    /**
     * @return the aggregation of the glossary's {@code chapters}, numbers within 5 % and days within 7 agreeing
     */
    public static AnchorMetadata of(List<? extends Chapter> chapters)
    {
        return new AnchorMetadata(chapters.stream().map(Chapter::key).toList(), IDENTITY, 0.05, Duration.ofDays(7));
    }

    public Map<String, MetadataValue> aggregate(Collection<TermEntry> same)
    {
        Map<String, MetadataValue> metadata = new LinkedHashMap<>();
        for (String key : this.keys)
        {
            if (this.identity.contains(key))
                continue;
            List<MetadataValue> values = same.stream().map(entry -> entry.metadata().get(key)).filter(Objects::nonNull).toList();
            if (!values.isEmpty())
                this.agreed(values).ifPresent(value -> metadata.put(key, value));
        }
        return metadata;
    }

    private Optional<MetadataValue> agreed(List<MetadataValue> values)
    {
        MetadataValue common = mostCommon(values);
        if (values.stream().allMatch(common::equals))
            return Optional.of(common);
        if (values.stream().allMatch(value -> value instanceof Numeric || value instanceof NumericRange))
            return Optional.of(this.numbers(values, common));
        if (values.stream().allMatch(Timestamp.class::isInstance))
        {
            List<Instant> instants = values.stream().map(value -> ((Timestamp) value).value()).sorted().toList();
            return Duration.between(instants.getFirst(), instants.getLast()).compareTo(this.days) <= 0 ? Optional.of(common) : Optional.empty();
        }
        /* texts, flags, lists and prices that differ: offerings set prices, and nothing tells which text is right */
        return Optional.empty();
    }

    /* close numbers agree on the most common; others span a range */
    private MetadataValue numbers(List<MetadataValue> values, MetadataValue common)
    {
        List<BigDecimal> bounds = values.stream()
            .flatMap(value -> value instanceof NumericRange range ? Stream.of(range.min(), range.max()) : Stream.of(((Numeric) value).value()))
            .sorted()
            .toList();
        BigDecimal low = bounds.getFirst();
        BigDecimal high = bounds.getLast();
        boolean close = high.signum() > 0 && high.subtract(low).doubleValue() / high.doubleValue() < this.closeness;
        if (close && common instanceof Numeric)
            return common;
        String unit = values.getFirst() instanceof Numeric numeric ? numeric.unit() : ((NumericRange) values.getFirst()).unit();
        return MetadataValue.numericRange(low, high, unit);
    }

    /* the most common value, the first given on a tie */
    private static MetadataValue mostCommon(List<MetadataValue> values)
    {
        Map<MetadataValue, Long> counts = values.stream().collect(Collectors.groupingBy(Function.identity(), LinkedHashMap::new, Collectors.counting()));
        return counts.entrySet().stream().max(Comparator.comparingLong(Map.Entry::getValue)).map(Map.Entry::getKey).orElseThrow();
    }
}
