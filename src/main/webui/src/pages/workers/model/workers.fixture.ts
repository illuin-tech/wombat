import type { WorkerStatus } from '@/domain/worker'

/** Workers as `api/workers` serves them, for the specs of the page. */
export const healthy: WorkerStatus = {
  id: 'east',
  health: 'HEALTHY',
  lastContactAt: '2026-01-01T00:00:00Z',
  info: {
    at: '2026-01-01T00:00:00Z',
    version: '1.2.3',
    versionDiffers: false,
    instance: 'east-pod-0',
    startedAt: '2025-12-31T00:00:00Z',
    heartbeat: '10s',
    environmentsFile: 'monitored/monitored-environments.yaml',
    environmentsApi: true,
    modules: [
      { type: 'tech.illuin.wombat-module.kubernetes-api', active: true, activeHere: true },
      { type: 'tech.illuin.wombat-module.llm-static', active: false, activeHere: true },
    ],
    sampling: [
      { environment: 'prod', asset: 'cluster', type: 'tech.illuin.wombat-module.kubernetes-api', every: 10, lastAt: '2026-01-01T00:00:00Z', lastMetrics: 42, stalled: false },
    ],
  },
  declaration: {
    at: '2026-01-01T00:00:00Z',
    environments: [{ id: 'prod', workspace: null }, { id: 'lab', workspace: 'research' }],
    assets: 3,
    families: { KUBERNETES_CONTAINER: 2, LLM: 1 },
  },
  declarationError: null,
  lastPushAt: '2026-01-01T00:00:00Z',
  pushes: [{ window: '2025-12-31T23:55:00Z', at: '2026-01-01T00:00:00Z', saved: 12, lost: 0 }],
  pushedAssets: [
    { environment: 'prod', asset: 'cluster', type: 'tech.illuin.wombat-module.kubernetes-api', saved: 12, lost: 0, lastSavedAt: '2026-01-01T00:00:00Z', lastLostAt: null, reason: null },
  ],
  healthHistory: [{ since: '2025-12-31T00:00:00Z', health: 'HEALTHY' }],
}

export const failing: WorkerStatus = {
  id: 'west',
  health: 'FAILING',
  lastContactAt: '2026-01-01T00:00:00Z',
  info: {
    ...healthy.info!,
    version: '1.1.0',
    versionDiffers: true,
    modules: [{ type: 'tech.illuin.wombat-module.llm-metrics', active: true, activeHere: false }],
    sampling: [
      { environment: 'aws', asset: 'eks', type: 'tech.illuin.wombat-module.kubernetes-api', every: 60, lastAt: null, lastMetrics: null, stalled: true },
    ],
  },
  declaration: null,
  declarationError: { at: '2026-01-01T00:00:00Z', message: 'Asset a of type t is not monitorable' },
  lastPushAt: '2026-01-01T00:00:00Z',
  pushes: [{ window: '2025-12-31T23:55:00Z', at: '2026-01-01T00:00:00Z', saved: 1, lost: 3 }],
  pushedAssets: [
    { environment: 'aws', asset: 'eks', type: 'tech.illuin.wombat-module.kubernetes-api', saved: 1, lost: 0, lastSavedAt: '2026-01-01T00:00:00Z', lastLostAt: null, reason: null },
    { environment: 'aws', asset: 'llm', type: 'tech.illuin.wombat-module.llm-metrics', saved: 0, lost: 3, lastSavedAt: null, lastLostAt: '2026-01-01T00:00:00Z', reason: 'No active module for asset type tech.illuin.wombat-module.llm-metrics' },
  ],
  healthHistory: [{ since: '2026-01-01T00:00:00Z', health: 'FAILING' }],
}
