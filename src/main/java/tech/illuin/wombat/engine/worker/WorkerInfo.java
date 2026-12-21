package tech.illuin.wombat.engine.worker;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;

/**
 * What a worker tells its aggregator about itself, every minute along its declaration: what it runs and how it is
 * configured. Shown on the aggregator's {@code GET api/workers}, see {@link WorkerRegistry}.
 *
 * @param version          its Wombat version ({@code quarkus.application.version})
 * @param instance         its {@code wombat.module.deployment.instance-id}, the host name by default: e.g. its pod
 * @param startedAt        when its process started
 * @param heartbeat        how often it samples its assets ({@code wombat.monitor.heartbeat}), e.g. {@code 10s}
 * @param environmentsFile its {@code wombat.monitor.environments-file}
 * @param environmentsApi  whether its environments are also managed through its API ({@code wombat.worker.environments.api})
 * @param modules          the modules it detects
 * @param sampling         how its sampled assets fare, {@code null} from a worker older than this field
 */
public record WorkerInfo(
    @NotBlank String version,
    @NotBlank String instance,
    @NotNull Instant startedAt,
    @NotBlank String heartbeat,
    String environmentsFile,
    boolean environmentsApi,
    @NotNull List<@NotNull @Valid Module> modules,
    List<@NotNull @Valid Sampling> sampling
)
{
    /** @param active whether it samples the assets of this module */
    public record Module(@NotBlank String type, boolean active) {}

    /**
     * An asset the worker samples. Its source failing is only logged by the worker: an asset not sampled for long is one
     * failing, e.g. as its cluster can't be reached.
     *
     * @param every       how often it is sampled, in seconds: the heartbeat, or its period rounded up to heartbeats
     * @param lastAt      when it was last sampled, {@code null} if it was not since the worker started
     * @param lastMetrics how many metrics its last sample got, {@code null} if none
     */
    public record Sampling(
        @NotBlank String environment,
        @NotBlank String asset,
        @NotBlank String type,
        @Min(1) long every,
        Instant lastAt,
        Integer lastMetrics
    ) {}
}
