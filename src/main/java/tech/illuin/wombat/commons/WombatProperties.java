package tech.illuin.wombat.commons;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import tech.illuin.wombat.engine.evaluation.CachedAssetEvaluatorProperties;
import tech.illuin.wombat.engine.module.extension.WombatModuleProperties;
import tech.illuin.wombat.engine.monitor.MonitorProperties;
import tech.illuin.wombat.persistence.backend.push.WorkerProperties;

@ConfigMapping(prefix = "wombat")
public interface WombatProperties
{
    @WithDefault("standalone")
    NodeMode mode();

    WorkerProperties worker();

    MonitorProperties monitor();

    EvaluatorProperties evaluator();

    WombatModuleProperties module();

    interface EvaluatorProperties
    {
        CachedAssetEvaluatorProperties cache();

        InferredProfilesProperties inferredProfiles();
    }

    interface InferredProfilesProperties
    {
        /**
         * How often the profiles inferred for the assets are recorded, read by the scheduler of
         * {@link tech.illuin.wombat.engine.context.asset.InferredProfileRecorder}: a duration, or {@code off}.
         */
        @WithDefault("10m")
        String recordingInterval();
    }
}
