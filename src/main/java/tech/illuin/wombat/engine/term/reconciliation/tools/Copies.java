package tech.illuin.wombat.engine.term.reconciliation.tools;


import tech.illuin.wombat.core.term.VariantRelation;
import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * What tells a copy of a model from the model (D5): a quantized copy, by its key or its declared relation, or the model
 * packaged for another framework, by its key.
 */
public final class Copies
{
    private final Pattern quantized;
    private final Pattern packaging;
    private final boolean asVariant;

    public static final Copies DEFAULT = new Copies(
        Pattern.compile("(^|-)(\\d+bit|gguf|awq|gptq|fp8|nvfp4|mxfp4|int4|int8|mlx|exl2|bnb)(-|$)", Pattern.CASE_INSENSITIVE),
        Pattern.compile("(^|-)(keras|pytorch|flax|jax|tflite|onnx)(-|$)", Pattern.CASE_INSENSITIVE),
        true
    );

    /**
     * @param quantized a word of a quantized copy's key, e.g. {@code gguf}, {@code awq}
     * @param packaging a word of a repackaged copy's key, e.g. {@code onnx}
     * @param asVariant whether copies are variants of their model; when not, every term is a model
     */
    public Copies(Pattern quantized, Pattern packaging, boolean asVariant)
    {
        this.quantized = quantized;
        this.packaging = packaging;
        this.asVariant = asVariant;
    }

    public Pattern quantized()
    {
        return this.quantized;
    }

    /**
     * @param declaring whether what {@code term} declares counts: a repo another catalog names as a model's weights, or
     *                  that declares a base it isn't named after, is a model unless its key says otherwise
     * @return {@link VariantRelation#QUANTIZED} or {@link VariantRelation#PACKAGING} for a copy, empty for a model
     */
    public Optional<VariantRelation> of(Candidate term, boolean declaring)
    {
        if (!this.asVariant)
            return Optional.empty();
        boolean declared = declaring && Facts.text(term, "base-model-relation").filter("quantized"::equals).isPresent();
        if (declared || this.quantized.matcher(term.key()).find())
            return Optional.of(VariantRelation.QUANTIZED);
        if (this.packaging.matcher(term.key()).find())
            return Optional.of(VariantRelation.PACKAGING);
        return Optional.empty();
    }

    /**
     * @return a copy's key up to the first word that makes it one: {@code codegemma-2b} for {@code codegemma-2b-GGUF}
     */
    public String base(String key)
    {
        String segment = key.split(":")[0];
        String[] words = segment.substring(segment.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT).replace('_', '-').replace('.', '-').split("-", -1);
        int cut = 0;
        while (cut < words.length && !this.quantized.matcher(words[cut]).find() && !this.packaging.matcher(words[cut]).find())
            cut++;
        return Arrays.stream(words, 0, cut).collect(Collectors.joining("-"));
    }
}
