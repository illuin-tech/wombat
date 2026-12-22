<script setup lang="ts">
import { ref, shallowRef } from 'vue'
import { RouterLink } from 'vue-router'
import { formatTimeAgo, useIntervalFn } from '@vueuse/core'
import { FAMILY_ORDER } from '@/domain/assetTypeDisplay'
import type { WorkerStatus } from '@/domain/worker'
import { asUserDate } from '@/services/format/formatters'
import { workspaceLocation } from '@/services/tools/workspace'
import AssetTypeTag from '@/components/AssetTypeTag.vue'
import DataTable from '@/components/DataTable.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import WorkerChip from '@/components/WorkerChip.vue'
import HealthBand from '@/pages/workers/components/HealthBand.vue'
import PushBars from '@/pages/workers/components/PushBars.vue'
import { formatEvery, HEALTH_HINTS, HEALTH_LABELS, HEALTH_TONES, moduleName, modulesMissingHere, stalledAssets, versionDiffers } from '@/pages/workers/model/workerHealth'

/** `aggregatorVersion` flags the workers running another version. */
const props = defineProps<{ workers: WorkerStatus[]; loading?: boolean; aggregatorVersion?: string | null }>()
/* Ages tick between two refreshes of the list */
const now = shallowRef(new Date())
useIntervalFn(() => { now.value = new Date() }, 5000)
const expanded = ref(new Set<string>())
const skeletonRows = [0, 1, 2]
const COLUMNS = 9

function ago(at: string): string {
  return formatTimeAgo(new Date(at), {}, now.value)
}

function plural(count: number, noun: string): string {
  return `${count} ${noun}${count === 1 ? '' : 's'}`
}

function families(worker: WorkerStatus) {
  const counts = worker.declaration?.families ?? {}
  return FAMILY_ORDER.filter(family => (counts[family] ?? 0) > 0).map(family => ({ family, count: counts[family]! }))
}

function hasIssues(worker: WorkerStatus): boolean {
  return !!worker.declarationError || (worker.push?.errors.length ?? 0) > 0 || modulesMissingHere(worker).length > 0 || stalledAssets(worker).length > 0
}

function activeModules(worker: WorkerStatus): number {
  return (worker.info?.modules ?? []).filter(module => module.active).length
}

function toggle(id: string): void {
  const next = new Set(expanded.value)
  if (next.has(id)) next.delete(id)
  else next.add(id)
  expanded.value = next
}

function differs(worker: WorkerStatus): boolean {
  return versionDiffers(worker, props.aggregatorVersion)
}
</script>

<template>
  <DataTable title="Workers">
    <table class="worker-table">
      <thead><tr><th>Worker</th><th>Version</th><th>Health, 6h</th><th>Last contact</th><th>Declaration</th><th>Last push</th><th>Pushes, 6h</th><th>Issues</th><th></th></tr></thead>
      <tbody>
        <template v-if="loading">
          <tr v-for="row in skeletonRows" :key="row">
            <td v-for="cell in COLUMNS" :key="cell"><SkeletonBlock :width="cell === 1 ? '100px' : '64px'" height="12px" /></td>
          </tr>
        </template>
        <template v-else>
          <template v-for="worker in workers" :key="worker.id">
            <tr class="worker-row" :class="{ inactive: worker.health === 'SILENT' }">
              <td class="name">
                <div class="worker-name">
                  <WorkerChip :worker="worker.id" />
                  <span class="status-chip worker-status" :class="HEALTH_TONES[worker.health]" :title="HEALTH_HINTS[worker.health]">{{ HEALTH_LABELS[worker.health] }}</span>
                </div>
                <div v-if="worker.info" class="worker-detail" title="Its instance id, the host name by default">{{ worker.info.instance }}</div>
              </td>
              <td>
                <template v-if="worker.info">
                  <code>{{ worker.info.version }}</code>
                  <span v-if="differs(worker)" class="status-chip warn worker-version-chip" :title="`The aggregator runs ${aggregatorVersion}`">Differs</span>
                </template>
                <span v-else class="worker-none" title="It did not tell its info yet, e.g. a worker older than its aggregator">Unknown</span>
              </td>
              <td class="worker-chart-cell"><HealthBand :worker="worker" :now="now" /></td>
              <td :title="asUserDate(worker.lastContactAt)">{{ ago(worker.lastContactAt) }}</td>
              <td>
                <template v-if="worker.declaration">
                  <span :title="asUserDate(worker.declaration.at)">{{ ago(worker.declaration.at) }}</span>
                  <div class="worker-detail">
                    {{ plural(worker.declaration.environments.length, 'environment') }}<template v-if="worker.declaration.assets === 0">, no asset</template>
                    <span class="worker-families"><AssetTypeTag v-for="entry in families(worker)" :key="entry.family" :family="entry.family" :count="entry.count" /></span>
                  </div>
                </template>
                <span v-else class="worker-none">None accepted yet</span>
              </td>
              <td>
                <template v-if="worker.push">
                  <span :title="asUserDate(worker.push.at)">{{ ago(worker.push.at) }}</span>
                  <div class="worker-detail push-series" title="Each metric of an asset, e.g. the CPU of a container, aggregated over the worker's window">
                    {{ worker.push.saved + worker.push.skipped }} series<template v-if="worker.push.skipped > 0">: {{ worker.push.saved }} saved, <span class="worker-warning">{{ worker.push.skipped }} skipped</span></template><template v-else> saved</template>
                  </div>
                </template>
                <span v-else class="worker-none" title="A worker only pushes once it sampled something">None yet</span>
              </td>
              <td class="worker-chart-cell"><PushBars :worker="worker" :now="now" /></td>
              <td class="worker-issues">
                <div v-if="worker.declarationError" class="worker-warning" :title="asUserDate(worker.declarationError.at)">
                  Declaration rejected {{ ago(worker.declarationError.at) }}: {{ worker.declarationError.message }}
                </div>
                <div v-if="stalledAssets(worker).length > 0" class="worker-warning stalled-issue" title="Its source likely fails, e.g. the cluster can't be reached: the worker's logs tell why">
                  {{ plural(stalledAssets(worker).length, 'asset') }} not sampled lately: {{ stalledAssets(worker).map(asset => asset.asset).join(', ') }}
                </div>
                <div v-if="modulesMissingHere(worker).length > 0" class="worker-warning">
                  {{ plural(modulesMissingHere(worker).length, 'module') }} not active on the aggregator
                </div>
                <details v-if="worker.push && worker.push.errors.length > 0" class="worker-warning">
                  <summary>{{ plural(worker.push.errors.length, 'asset') }} skipped in the last push</summary>
                  <ul>
                    <li v-for="error in worker.push.errors" :key="`${error.assetId} ${error.reason}`">
                      <code>{{ error.assetId }}</code>: {{ error.reason }} ({{ plural(error.count, 'metric') }})
                    </li>
                  </ul>
                </details>
                <span v-if="!hasIssues(worker)" class="worker-none">—</span>
              </td>
              <td class="record-row-actions">
                <button type="button" class="btn-link-inline worker-toggle" :aria-expanded="expanded.has(worker.id)" :aria-controls="`worker-details-${worker.id}`" @click="toggle(worker.id)">
                  {{ expanded.has(worker.id) ? 'Hide' : 'Details' }}
                </button>
              </td>
            </tr>
            <tr v-if="expanded.has(worker.id)" :id="`worker-details-${worker.id}`" class="worker-details">
              <td :colspan="COLUMNS">
                <div class="worker-details-grid">
                  <section>
                    <h4>Configuration</h4>
                    <dl v-if="worker.info">
                      <dt>Started</dt><dd :title="asUserDate(worker.info.startedAt)">{{ ago(worker.info.startedAt) }}</dd>
                      <dt>Samples every</dt><dd>{{ worker.info.heartbeat }}</dd>
                      <dt>Environments from</dt>
                      <dd>
                        <template v-if="worker.info.environmentsFile"><code>{{ worker.info.environmentsFile }}</code></template><template v-else>No file</template>
                        <template v-if="worker.info.environmentsApi">, and its API</template>
                      </dd>
                      <dt>Reported</dt><dd :title="asUserDate(worker.info.at)">{{ ago(worker.info.at) }}</dd>
                    </dl>
                    <p v-else class="worker-none">It did not tell its configuration yet: a worker older than its aggregator never does.</p>
                  </section>
                  <section>
                    <h4>Environments</h4>
                    <details v-if="worker.declaration && worker.declaration.environments.length > 0" class="worker-expandable environments-list">
                      <summary>{{ plural(worker.declaration.environments.length, 'environment') }}</summary>
                      <ul class="worker-list">
                        <li v-for="environment in worker.declaration.environments" :key="environment.id">
                          <RouterLink :to="workspaceLocation('environment', { id: environment.id }, undefined, environment.workspace)">{{ environment.id }}</RouterLink>
                          <span v-if="environment.workspace" class="worker-detail"> in {{ environment.workspace }}</span>
                        </li>
                      </ul>
                    </details>
                    <p v-else class="worker-none">None declared.</p>
                  </section>
                  <section>
                    <h4>Sampling</h4>
                    <details v-if="worker.info?.sampling && worker.info.sampling.length > 0" class="worker-expandable sampling-list" :open="stalledAssets(worker).length > 0">
                      <summary>
                        {{ plural(worker.info.sampling.length, 'asset') }}<template v-if="stalledAssets(worker).length > 0">, <span class="worker-warning">{{ stalledAssets(worker).length }} not sampled lately</span></template>
                      </summary>
                      <ul class="worker-list">
                        <li v-for="asset in worker.info.sampling" :key="`${asset.environment} ${asset.asset}`" :title="asset.type">
                          <code>{{ asset.asset }}</code>
                          <span class="worker-detail"> in {{ asset.environment }}, every {{ formatEvery(asset.every) }}: </span>
                          <span v-if="asset.lastAt" :class="asset.stalled ? 'worker-warning' : 'worker-detail'" :title="asUserDate(asset.lastAt)">
                            sampled {{ ago(asset.lastAt) }}<template v-if="asset.lastMetrics !== null">, {{ plural(asset.lastMetrics, 'metric') }}</template>
                          </span>
                          <span v-else :class="asset.stalled ? 'worker-warning' : 'worker-detail'">not sampled since the worker started</span>
                        </li>
                      </ul>
                      <p v-if="stalledAssets(worker).length > 0" class="worker-detail">Its source likely fails, e.g. the cluster can't be reached: the worker's logs tell why.</p>
                    </details>
                    <p v-else-if="worker.info?.sampling" class="worker-none">It samples no asset.</p>
                    <p v-else class="worker-none sampling-unknown">Unknown: it does not tell, being older than the aggregator.</p>
                  </section>
                  <section>
                    <h4>Modules</h4>
                    <details v-if="worker.info && worker.info.modules.length > 0" class="worker-expandable modules-list" :open="modulesMissingHere(worker).length > 0">
                      <summary>
                        {{ plural(worker.info.modules.length, 'module') }}, {{ activeModules(worker) }} active<template v-if="modulesMissingHere(worker).length > 0">, <span class="worker-warning">{{ modulesMissingHere(worker).length }} not on the aggregator</span></template>
                      </summary>
                      <ul class="worker-list">
                        <li v-for="module in worker.info.modules" :key="module.type" :title="module.type" :class="{ 'worker-none': !module.active }">
                          {{ moduleName(module.type) }}
                          <span v-if="!module.active" class="worker-detail"> (disabled)</span>
                          <span v-else-if="!module.activeHere" class="status-chip warn" title="Its metrics are skipped when pushed: enable it in Settings > Modules">Not active on the aggregator</span>
                        </li>
                      </ul>
                    </details>
                    <p v-else class="worker-none">Unknown.</p>
                  </section>
                </div>
                <section class="worker-charts">
                  <div>
                    <h4>Health, last 6 hours (UTC)</h4>
                    <HealthBand :worker="worker" :now="now" large />
                  </div>
                  <div>
                    <h4>Pushes, last 6 hours (UTC)</h4>
                    <PushBars :worker="worker" :now="now" large />
                  </div>
                </section>
              </td>
            </tr>
          </template>
        </template>
      </tbody>
    </table>
    <div v-if="!loading && workers.length === 0" class="table-empty">
      No worker called this aggregator since it started. A worker declares its environments every minute.
    </div>
  </DataTable>
</template>

<style scoped>
.worker-detail { font-size: 12px; color: var(--text-dim); margin-top: 2px; }
.worker-none { color: var(--text-dim); }
.worker-warning { color: var(--accent-orange); }
.worker-issues { max-width: 360px; }
.worker-issues > * + * { margin-top: 6px; }
.worker-warning summary { cursor: pointer; }
.worker-warning ul { margin: 4px 0 0; padding-left: 18px; color: var(--text); }
.worker-families { display: inline-flex; gap: 4px; margin-left: 6px; vertical-align: middle; }
.worker-version-chip { margin-left: 6px; }
.worker-name { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; }
.worker-chart-cell { white-space: nowrap; vertical-align: middle; }
.worker-charts { display: grid; grid-template-columns: repeat(auto-fit, minmax(320px, 1fr)); align-items: start; gap: 12px 24px; padding: 16px 0 4px; margin-top: 12px; border-top: 1px solid var(--border); }
.worker-charts h4 { margin: 0 0 6px; font-size: 12px; text-transform: uppercase; letter-spacing: 0.04em; color: var(--text-dim); }
.worker-details > td { background: var(--surface2); }
.worker-details-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 16px; padding: 4px 0; }
.worker-details-grid h4 { margin: 0 0 6px; font-size: 12px; text-transform: uppercase; letter-spacing: 0.04em; color: var(--text-dim); }
.worker-details-grid dl { display: grid; grid-template-columns: auto 1fr; gap: 4px 12px; margin: 0; }
.worker-details-grid dt { color: var(--text-dim); }
.worker-details-grid dd { margin: 0; }
.worker-list { margin: 0; padding: 0; list-style: none; display: grid; gap: 4px; }
.worker-list .status-chip { margin-left: 6px; }
.worker-expandable summary { cursor: pointer; margin-bottom: 4px; }
.worker-expandable[open] summary { margin-bottom: 6px; }
.worker-expandable > p { margin: 6px 0 0; }
</style>
