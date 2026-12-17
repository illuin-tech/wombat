package tech.illuin.wombat.engine.module.runtime;

import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.InferableProfile;
import tech.illuin.wombat.core.asset.type.ModuleType;
import tech.illuin.wombat.core.evaluation.WombatEvaluationException;
import tech.illuin.wombat.core.evaluation.WombatEvaluationResolver;
import tech.illuin.wombat.core.evaluation.WombatProfileResolver;
import tech.illuin.wombat.core.activity.WombatActivityResolver;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.source.WombatSource;
import tech.illuin.wombat.core.module.ReferentialFactory;

import java.util.Optional;
import java.util.function.Function;

/**
 * A module whose profile-resolver infers no profile for the assets of a worker: only the worker reaches their cluster.
 * The worker reports what it infers with its declaration, and the evaluator reads it from the asset's history; until the
 * first report, the asset cannot be evaluated.
 *
 * @param owners the worker owning an asset, by its id; empty for the instance's own assets
 */
record WorkerReportedProfiles(WombatModule module, Function<String, Optional<String>> owners) implements WombatModule
{
    @Override
    public ModuleType type()
    {
        return this.module.type();
    }

    @Override
    public Optional<String> description()
    {
        return this.module.description();
    }

    @Override
    public Optional<Class<? extends AssetProfile>> profileClass()
    {
        return this.module.profileClass();
    }

    @Override
    public Optional<Class<? extends Settings>> settingsClass()
    {
        return this.module.settingsClass();
    }

    @Override
    public Optional<ReferentialFactory> referential()
    {
        return this.module.referential();
    }

    @Override
    public void close()
    {
        this.module.close();
    }

    @Override
    public Optional<ProcessorFactory<WombatSource>> source()
    {
        return this.module.source();
    }

    @Override
    public Optional<ProcessorFactory<WombatActivityResolver>> activityResolver()
    {
        return this.module.activityResolver();
    }

    @Override
    public Optional<ProcessorFactory<WombatEvaluationResolver>> impactResolver()
    {
        return this.module.impactResolver();
    }

    @Override
    public Optional<ProcessorFactory<WombatEvaluationResolver>> costResolver()
    {
        return this.module.costResolver();
    }

    @Override
    public Optional<ProcessorFactory<WombatProfileResolver>> profileResolver()
    {
        return this.module.profileResolver().map(factory -> (services, asset) -> {
            WombatProfileResolver resolver = factory.create(services, asset);
            return this.owners.apply(asset.identity().id())
                .<WombatProfileResolver>map(worker -> new Waiting(resolver, worker))
                .orElse(resolver);
        });
    }

    /* Serves the assets the module's resolver serves, which builds no client until it infers */
    private record Waiting(WombatProfileResolver resolver, String worker) implements WombatProfileResolver, AutoCloseable
    {
        @Override
        public boolean accept(Asset asset)
        {
            return this.resolver.accept(asset);
        }

        @Override
        public AssetProfile resolve(AssetIdentity identity, AssetProfile declared, Settings settings) throws WombatEvaluationException
        {
            if (!(declared instanceof InferableProfile))
                return this.resolver.resolve(identity, declared, settings);
            throw new WombatEvaluationException("Waiting for worker " + this.worker + " to report the profile of asset " + identity.id());
        }

        @Override
        public void close() throws Exception
        {
            if (this.resolver instanceof AutoCloseable closeable)
                closeable.close();
        }
    }
}
