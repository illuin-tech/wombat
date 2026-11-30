package tech.illuin.wombat.persistence.backend.push;

import io.smallrye.config.WithDefault;

import java.util.Optional;

public interface WorkerProperties
{
    Optional<String> id();

    Optional<AggregatorProperties> aggregator();

    EnvironmentsProperties environments();

    interface EnvironmentsProperties
    {
        /**
         * Whether environments and assets are also managed through {@code api/environments} and {@code api/assets}, on
         * top of the {@code wombat.monitor.environments-file}: e.g. by a sidecar listing the namespaces of its cluster.
         */
        @WithDefault("false")
        boolean api();
    }
}
