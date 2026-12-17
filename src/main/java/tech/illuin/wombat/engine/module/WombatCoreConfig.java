package tech.illuin.wombat.engine.module;

import tech.illuin.wombat.engine.context.asset.persistence.AssetRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Disposes;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Singleton;
import tech.illuin.wombat.commons.WombatProperties;
import tech.illuin.wombat.core.context.WombatContextProvider;
import tech.illuin.wombat.engine.context.asset.RecordedVersionHistory;
import tech.illuin.wombat.core.evaluation.AssetEvaluator;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.KubernetesMetricResolver;
import tech.illuin.wombat.core.evaluation.impact.llm.LLMMetricResolver;
import tech.illuin.wombat.core.module.MetricResolvers;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.module.WombatServices;
import tech.illuin.wombat.core.secret.SecretResolver;
import tech.illuin.wombat.core.source.persistence.WombatMetricPersister;
import tech.illuin.wombat.engine.module.runtime.CoreDeploymentFactory;
import tech.illuin.wombat.engine.module.runtime.CoreRuntime;
import tech.illuin.wombat.engine.module.runtime.RuntimeAssetEvaluator;
import tech.illuin.wombat.engine.module.settings.ModuleSettingsReader;
import tech.illuin.wombat.engine.term.CatalogTermResolver;
import tech.illuin.wombat.engine.term.TermCatalog;
import tech.illuin.wombat.engine.term.TermGraph;
import tech.illuin.wombat.engine.term.persistence.TermRepository;
import tech.illuin.wombat.engine.term.reconciliation.evidence.TermEvidence;
import tech.illuin.wombat.engine.term.reconciliation.tools.ModelKeyParser;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Wires the running core: the factory assembling a deployment out of the app's beans, the runtime swapping deployments
 * on redeploy, and the evaluator following the running one. Which deployment runs is decided by
 * {@link tech.illuin.wombat.engine.module.runtime.CoreDeploymentService}.
 */
@ApplicationScoped
public class WombatCoreConfig
{
    /* Leaves the calls that already hold a replaced deployment time to complete before it is closed */
    private static final Duration RETIRED_DEPLOYMENT_GRACE_DELAY = Duration.ofSeconds(60);

    /**
     * The services handed to the modules: the secrets they read credentials from, the metric store sourced metrics are
     * read back from, the terms the catalog holds, and their own settings, read once here. The catalog is built with
     * these services, so it is looked up on use. Assets are evaluated with the profiles their recorded history tells.
     */
    @Singleton
    public WombatServices provideWombatServices(
        SecretResolver secrets,
        KubernetesMetricResolver kubernetesMetrics,
        LLMMetricResolver llmMetrics,
        ModuleSettingsReader settings,
        Instance<TermCatalog> catalog,
        TermGraph graph
    ) {
        CatalogTermResolver terms = new CatalogTermResolver(catalog::get, graph, ModelKeyParser.DEFAULT, TermEvidence.DEFAULT);
        return new WombatServices(secrets, new MetricResolvers(kubernetesMetrics, llmMetrics), terms, settings.read());
    }

    @ApplicationScoped
    public CoreDeploymentFactory provideCoreDeploymentFactory(
        WombatContextProvider contextProvider,
        WombatServices services,
        WombatMetricPersister persister,
        RecordedVersionHistory versionHistory,
        List<WombatModule> modules,
        WombatProperties wombat,
        AssetRepository assets
    ) {
        return new CoreDeploymentFactory(
            contextProvider,
            services,
            persister,
            versionHistory,
            modules,
            wombat.evaluator().cache(),
            assets::findOwner
        );
    }

    /**
     * The terms the modules know: listed apart from the running core, since a redeploy would otherwise lose them.
     */
    @Singleton
    public TermCatalog provideTermCatalog(List<WombatModule> modules, WombatServices services, TermRepository repository)
    {
        return TermCatalog.of(modules, services, repository);
    }

    public void closeTermCatalog(@Disposes TermCatalog catalog)
    {
        catalog.close();
    }

    @ApplicationScoped
    public CoreRuntime provideCoreRuntime(CoreDeploymentFactory factory)
    {
        return new CoreRuntime(factory, CompletableFuture.delayedExecutor(RETIRED_DEPLOYMENT_GRACE_DELAY.toSeconds(), TimeUnit.SECONDS));
    }

    public void closeCoreRuntime(@Disposes CoreRuntime runtime)
    {
        runtime.close();
    }

    /**
     * Delegates to the current deployment on every call, so that its holders follow redeploys.
     */
    @Singleton
    public AssetEvaluator provideAssetEvaluator(CoreRuntime runtime)
    {
        return new RuntimeAssetEvaluator(runtime);
    }
}
