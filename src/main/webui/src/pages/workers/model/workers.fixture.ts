import type { WorkerStatus } from '@/domain/worker'

/** Workers as `api/workers` serves them, for the specs of the page. */
export const healthy: WorkerStatus = {
  id: 'east',
  health: 'HEALTHY',
  lastContactAt: '2026-01-01T00:00:00Z',
  info: {
    at: '2026-01-01T00:00:00Z',
    version: '1.2.3',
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
  push: { at: '2026-01-01T00:00:00Z', saved: 12, skipped: 0, errors: [] },
  pushes: [{ at: '2026-01-01T00:00:00Z', saved: 12, skipped: 0 }],
  healthHistory: [{ since: '2025-12-31T00:00:00Z', health: 'HEALTHY' }],
}

export const failing: WorkerStatus = {
  id: 'west',
  health: 'FAILING',
  lastContactAt: '2026-01-01T00:00:00Z',
  info: {
    ...healthy.info!,
    version: '1.1.0',
    modules: [{ type: 'tech.illuin.wombat-module.llm-metrics', active: true, activeHere: false }],
    sampling: [
      { environment: 'aws', asset: 'eks', type: 'tech.illuin.wombat-module.kubernetes-api', every: 60, lastAt: null, lastMetrics: null, stalled: true },
    ],
  },
  declaration: null,
  declarationError: { at: '2026-01-01T00:00:00Z', message: 'Asset a of type t is not monitorable' },
  push: {
    at: '2026-01-01T00:00:00Z',
    saved: 1,
    skipped: 3,
    errors: [{ assetId: 'llm', assetType: 'tech.illuin.wombat-module.llm-metrics', reason: 'No active module for asset type tech.illuin.wombat-module.llm-metrics', count: 3 }],
  },
  pushes: [{ at: '2026-01-01T00:00:00Z', saved: 1, skipped: 3 }],
  healthHistory: [{ since: '2026-01-01T00:00:00Z', health: 'FAILING' }],
}
