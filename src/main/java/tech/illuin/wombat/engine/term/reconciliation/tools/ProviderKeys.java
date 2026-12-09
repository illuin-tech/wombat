package tech.illuin.wombat.engine.term.reconciliation.tools;

import java.util.Locale;
import java.util.Map;

/**
 * How provider keys compare: lowercase, {@code _} and {@code .} as {@code -}, read through explicit synonyms, and loosely
 * without separators nor a trailing "ai" ({@code mistralai}, {@code mistral}).
 */
public final class ProviderKeys
{
    private final Map<String, String> synonyms;
    private final boolean loose;

    /** Provider keys the keys cannot tell are one organisation */
    public static final Map<String, String> SYNONYMS = Map.of(
        "meta-llama", "meta",
        "qwen", "alibaba",
        "google-genai", "google",
        "z-ai", "zhipu",
        "huggingface-hub", "hugging-face",
        "ibm-granite", "ibm"
    );

    /**
     * @param loose whether keys compare without separators and a trailing "ai", the synonyms being {@link #SYNONYMS}
     */
    public ProviderKeys(boolean loose)
    {
        this(SYNONYMS, loose);
    }

    /**
     * @param synonyms a provider key read as another, the same organisation, e.g. {@code qwen} as {@code alibaba}
     * @param loose    whether keys compare without separators and a trailing "ai"
     */
    public ProviderKeys(Map<String, String> synonyms, boolean loose)
    {
        this.synonyms = Map.copyOf(synonyms);
        this.loose = loose;
    }

    public Map<String, String> synonyms()
    {
        return this.synonyms;
    }

    public boolean loose()
    {
        return this.loose;
    }

    public static String normalised(String key)
    {
        return key.toLowerCase(Locale.ROOT).replace('_', '-').replace('.', '-');
    }

    /** The key, normalised and read through the synonyms */
    public String of(String key)
    {
        String normalised = normalised(key);
        return this.synonyms.getOrDefault(normalised, normalised);
    }

    /** The key as groups compare it */
    public String compared(String key)
    {
        String read = this.of(key);
        return this.loose ? read.replace("-", "").replaceFirst("ai$", "") : read;
    }
}
