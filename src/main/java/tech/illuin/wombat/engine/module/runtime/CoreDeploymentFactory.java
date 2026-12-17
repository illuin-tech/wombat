package tech.illuin.wombat.engine.module.runtime;

import tech.illuin.wombat.core.WombatCore;
import tech.illuin.wombat.core.context.VersionHistory;
import tech.illuin.wombat.core.context.WombatContextProvider;
import tech.illuin.wombat.core.evaluation.AssetEvaluator;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.module.WombatServices;
import tech.illuin.wombat.core.source.AssetMonitor;
import tech.illuin.wombat.core.source.persistence.WombatMetricPersister;
import tech.illuin.wombat.engine.evaluation.CachedAssetEvaluator;
import tech.illuin.wombat.engine.evaluation.CachedAssetEvaluatorProperties;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Builds a {@link CoreDeployment} out of the beans the app provides: the context to resolve, the services modules draw
 * on (the secrets they read credentials from, the metric store sourced metrics are read back from, and their own
 * settings), the persister sourced metrics are written through, the profiles assets declared over time, and the requested
 * modules among those detected on this instance.
 */
public class CoreDeploymentFactory
{
    private final WombatContextProvider contextProvider;
    private final WombatServices services;
    private final WombatMetricPersister persister;
    private final VersionHistory versionHistory;
    private final Map<String, WombatModule> modules;
    private final CachedAssetEvaluatorProperties cacheProperties;
    private final Function<String, Optional<String>> owners;

    /**
     * @param owners the worker owning an asset, by its id, whose profile the core never infers; empty for the instance's
     *               own assets
     */
    public CoreDeploymentFactory(
        WombatContextProvider contextProvider,
        WombatServices services,
        WombatMetricPersister persister,
        VersionHistory versionHistory,
        List<WombatModule> modules,
        CachedAssetEvaluatorProperties cacheProperties,
        Function<String, Optional<String>> owners
    ) {
        this.contextProvider = contextProvider;
        this.services = services;
        this.persister = persister;
        this.versionHistory = versionHistory;
        this.modules = modules.stream().collect(Collectors.toMap(
            module -> module.type().name(),
            Function.identity()
        ));
        this.cacheProperties = cacheProperties;
        this.owners = owners;
    }

    /**
     * @param requested the names of the modules to deploy, in the order the core is built in, which is the order the
     *                  family modules of a family are tried in; those not detected here are reported as missing
     */
    public CoreDeployment create(long version, String id, List<String> requested)
    {
        List<WombatModule> deployed = requested.stream()
            .map(this.modules::get)
            .filter(Objects::nonNull)
            .toList();

        Set<String> missing = requested.stream()
            .filter(name -> !this.modules.containsKey(name))
            .collect(Collectors.toSet());

        /* The core holds nothing but the modules, which every deployment shares: it is only kept to build evaluators,
           and never closed */
        WombatCore core = this.createCore(deployed);
        AssetMonitor monitor = core.createMonitor();
        AssetEvaluator uncached = core.createEvaluator(this.versionHistory);
        AssetEvaluator evaluator = this.cacheProperties.enabled()
            ? new CachedAssetEvaluator(uncached, this.cacheProperties)
            : uncached;

        /* Evaluators for asset definitions (simulations) evaluate them as defined: they have no history */
        return new CoreDeployment(version, id, deployed, missing, monitor, evaluator, core::createEvaluator, Instant.now());
    }

    private WombatCore createCore(List<WombatModule> deployed)
    {
        List<WombatModule> modules = deployed.stream()
            .map(module -> module.profileResolver().isPresent() ? new WorkerReportedProfiles(module, this.owners) : module)
            .toList();
        return new WombatCore(this.contextProvider, this.services, this.persister, modules);
    }
}
