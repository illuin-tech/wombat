import type { ServiceFamily } from '@/domain/environment'

/** How a worker fares on the aggregator, from its last calls: the first that applies. */
export type WorkerHealth = 'SILENT' | 'LATE' | 'FAILING' | 'HEALTHY'

/** What a worker last told of itself, with whether each of its modules is active on the aggregator too. */
export interface WorkerInfo {
  at: string
  /** Its Wombat version. */
  version: string
  /** Whether the aggregator runs another one. */
  versionDiffers: boolean
  /** Its `wombat.module.deployment.instance-id`, the host name by default: e.g. its pod. */
  instance: string
  startedAt: string
  /** How often it samples its assets, e.g. `10s`. */
  heartbeat: string
  environmentsFile: string | null
  /** Whether its environments are also managed through its API, e.g. by a sidecar. */
  environmentsApi: boolean
  /** The modules it detects: the metrics of one active on the worker but not on the aggregator are skipped. */
  modules: { type: string; active: boolean; activeHere: boolean }[]
  /**
   * The assets it samples: one is `stalled` when not sampled for long when it told, e.g. as its source fails. `null`
   * from a worker which does not tell, being older than its aggregator.
   */
  sampling: AssetSampling[] | null
}

/** An asset a worker samples: its source failing is only logged by the worker, so an asset not sampled for long is one failing. */
export interface AssetSampling {
  environment: string
  /** As the worker knows it, without the `workerId.` prefix. */
  asset: string
  type: string
  /** How often it is sampled, in seconds. */
  every: number
  /** `null` if it was not sampled since the worker started. */
  lastAt: string | null
  lastMetrics: number | null
  /** No new sample for three intervals, and two minutes at least. */
  stalled: boolean
}

/** A worker which called the aggregator since it started: what `api/workers` serves. */
export interface WorkerStatus {
  id: string
  health: WorkerHealth
  /** Its last call, accepted or not. */
  lastContactAt: string
  /** What it last told of itself, `null` before it did: e.g. a worker older than its aggregator. */
  info: WorkerInfo | null
  /** Its last accepted declaration, `null` before the first one: its environments, `workspace` `null` for the default one, and its assets by family. */
  declaration: {
    at: string
    environments: { id: string; workspace: string | null }[]
    assets: number
    families: Partial<Record<ServiceFamily, number>>
  } | null
  /** Why its last declaration was rejected, or that none got through lately though it calls, `null` once one is accepted again. */
  declarationError: { at: string; message: string } | null
  /** Its last push to get through, `null` before the first one: a worker only pushes when it sampled something. */
  lastPushAt: string | null
  /** The windows it pushed over the last 6 hours, oldest first. */
  pushes: PushedWindow[]
  /** What it pushed for each asset over the last 6 hours. */
  pushedAssets: PushedAsset[]
  /** Its changes of health over the last 6 hours, oldest first: the first may predate them, and holds until the next. */
  healthHistory: { since: string; health: WorkerHealth }[]
}

/** A window of a worker, in series: each metric of an asset, e.g. the CPU of a container, the worker aggregated over it. */
export interface PushedWindow {
  /** Its start, on the worker's clock. */
  window: string
  /** When it was last pushed. */
  at: string
  saved: number
  /** Skipped, e.g. without an active module, or not saved as the aggregator failed to. */
  lost: number
}

/** The series pushed for an asset, as in {@link PushedWindow}. */
export interface PushedAsset {
  environment: string
  /** As the worker knows it, without the `workerId.` prefix. */
  asset: string
  type: string
  saved: number
  lost: number
  lastSavedAt: string | null
  lastLostAt: string | null
  /** Why the last ones lost were. */
  reason: string | null
}
