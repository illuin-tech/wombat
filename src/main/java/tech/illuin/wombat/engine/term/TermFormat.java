package tech.illuin.wombat.engine.term;

import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.asset.term.ServerProviderId;
import tech.illuin.wombat.core.term.Term;

import java.util.Arrays;
import java.util.Optional;
import java.util.function.Function;

/**
 * The format of the string properties holding a term, by type of term: asset schemas declare it, and the asset form
 * asks {@code api/terms} for the terms of that format. In the order the Encyclopaedia shows the types.
 */
public enum TermFormat
{
    MODEL_ID("model-id", ModelId.class, ModelId::of),
    MODEL_PROVIDER_ID("model-provider-id", ModelProviderId.class, ModelProviderId::of),
    SERVER_PROVIDER_ID("server-provider-id", ServerProviderId.class, ServerProviderId::of),
    CLOUD_INSTANCE_ID("cloud-instance-id", CloudInstanceId.class, CloudInstanceId::of),
    ;

    private final String format;
    private final Class<? extends Term> type;
    private final Function<String, ? extends Term> reader;

    TermFormat(String format, Class<? extends Term> type, Function<String, ? extends Term> reader)
    {
        this.format = format;
        this.type = type;
        this.reader = reader;
    }

    public String format()
    {
        return this.format;
    }

    public Class<? extends Term> type()
    {
        return this.type;
    }

    /**
     * @return the term {@code value} writes, of this format's type
     */
    public Term read(String value)
    {
        return this.reader.apply(value);
    }

    public static Optional<TermFormat> of(String format)
    {
        return Arrays.stream(values()).filter(value -> value.format.equals(format)).findFirst();
    }

    public static Optional<TermFormat> of(Class<?> type)
    {
        return Arrays.stream(values()).filter(value -> value.type == type).findFirst();
    }
}
