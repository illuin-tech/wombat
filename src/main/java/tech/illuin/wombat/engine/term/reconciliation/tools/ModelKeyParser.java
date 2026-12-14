package tech.illuin.wombat.engine.term.reconciliation.tools;

import tech.illuin.wombat.engine.term.reconciliation.tools.ModelKey.KeyDate;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a model term's key as the rules compare it ({@link ModelKey}).
 */
public final class ModelKeyParser
{
    private final Pattern moving;
    private final List<DateForm> dates;
    private final boolean keepDots;

    /** The defaults: {@code -latest}, every date form, dots kept */
    public static final ModelKeyParser DEFAULT = new ModelKeyParser(
        Pattern.compile("-latest$", Pattern.CASE_INSENSITIVE),
        List.of(DateForm.FULL, DateForm.MONTH_YEAR, DateForm.MONTH_DAY, DateForm.YEAR_MONTH),
        true
    );

    private static final Pattern DATE = Pattern.compile("-(\\d{8}|\\d{4}-\\d{2}-\\d{2}|\\d{2}-\\d{4}|\\d{2}-\\d{2}|\\d{4})$");

    /**
     * @param moving  what a moving alias ends with, e.g. {@code -latest}
     * @param dates   the date forms, tried in order
     * @param keepDots whether an anchor's key keeps the dots of the key as written (C20)
     */
    public ModelKeyParser(Pattern moving, List<DateForm> dates, boolean keepDots)
    {
        this.dates = List.copyOf(dates);
        this.moving = Objects.requireNonNull(moving, "moving cannot be null");
        this.keepDots = keepDots;
    }

    /**
     * @return the last path segment of {@code key}, its tier cut, lowercase, {@code _} as {@code -}, and its dots as
     *         {@code -} unless kept
     */
    public String written(String key)
    {
        String segment = key.split(":")[0];
        segment = segment.substring(segment.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT).replace('_', '-');
        return this.keepDots ? segment : segment.replace('.', '-');
    }

    public ModelKey parse(String key)
    {
        String written = this.written(key);
        String norm = written.replace('.', '-');
        Matcher alias = this.moving.matcher(norm);
        boolean moving = alias.find();
        if (moving)
            norm = alias.replaceFirst("");
        KeyDate date = null;
        Matcher dated = DATE.matcher(norm);
        if (dated.find())
        {
            date = this.date(dated.group(1)).orElse(null);
            if (date != null)
                norm = norm.substring(0, dated.start());
        }
        /* dots as - keep the length, so the written form cuts where the normalised one does */
        return new ModelKey(norm, written.substring(0, norm.length()), date, moving);
    }

    /**
     * @return whether {@code id} names a moving alias, e.g. a provider-model-id ending in {@code -latest}
     */
    public boolean moving(String id)
    {
        return this.moving.matcher(id).find();
    }

    /**
     * @return the settings, as the report shows them
     */
    public Map<String, Object> settings()
    {
        return Map.of("moving", this.moving.pattern(), "keep-dots", this.keepDots, "dates", this.dates.size());
    }

    private Optional<KeyDate> date(String raw)
    {
        return this.dates.stream().map(form -> form.read(raw)).flatMap(Optional::stream).findFirst();
    }
}
