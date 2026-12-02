package tech.illuin.wombat.engine.term;

import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.asset.term.ServerProviderId;
import tech.illuin.wombat.core.term.Term;

import java.util.Arrays;
import java.util.Optional;

/**
 * The format of the string properties holding a term, by type of term: asset schemas declare it, and the asset form
 * asks {@code api/terms} for the terms of that format.
 */
public enum TermFormat
{
    MODEL_PROVIDER_ID("model-provider-id", ModelProviderId.class),
    MODEL_ID("model-id", ModelId.class),
    SERVER_PROVIDER_ID("server-provider-id", ServerProviderId.class),
    CLOUD_INSTANCE_ID("cloud-instance-id", CloudInstanceId.class),
    ;

    private final String format;
    private final Class<? extends Term> type;

    TermFormat(String format, Class<? extends Term> type)
    {
        this.format = format;
        this.type = type;
    }

    public String format()
    {
        return this.format;
    }

    public Class<? extends Term> type()
    {
        return this.type;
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
