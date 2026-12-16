package tech.illuin.wombat.endpoint;

import io.quarkus.narayana.jta.QuarkusTransaction;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigurationHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetRepository;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentRepository;
import tech.illuin.wombat.engine.workspace.persistence.WorkspaceRepository;

import java.util.List;

/** Removes the environments and assets a controller test created through the API, with their histories. */
final class ContextControllerCleanup
{
    private ContextControllerCleanup() {}

    static void clean(
        EnvironmentRepository environments, AssetRepository assets,
        AssetProfileHistoryRepository profiles, AssetConfigurationHistoryRepository configurations,
        List<String> environmentIds, List<String> assetIds
    ) {
        QuarkusTransaction.requiringNew().run(() -> {
            for (String id : assetIds)
            {
                assets.findByIdOptional(id).ifPresent(assets::delete);
                profiles.listAll().stream().filter(period -> period.assetId.equals(id)).forEach(profiles::delete);
                configurations.listAll().stream().filter(period -> period.assetId.equals(id)).forEach(configurations::delete);
            }
            for (String id : environmentIds)
                environments.findByIdOptional(id).ifPresent(environments::delete);
        });
    }

    /** Removes the workspaces a test created, once their environments and simulations are gone. */
    static void cleanWorkspaces(WorkspaceRepository workspaces, List<String> workspaceIds)
    {
        QuarkusTransaction.requiringNew().run(() -> {
            for (String id : workspaceIds)
                workspaces.findByIdOptional(id).ifPresent(workspaces::delete);
        });
    }
}
