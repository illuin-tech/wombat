<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { RouterLink, type RouteLocationRaw } from 'vue-router'
import type { WorkerStatus } from '@/domain/worker'
import { asUserDate } from '@/services/format/formatters'
import { LIST_PAGE_SIZES } from '@/services/tools/usePage'
import { workspaceLocation } from '@/services/tools/workspace'
import DataTable from '@/components/DataTable.vue'
import ListPager from '@/components/ListPager.vue'
import Modal from '@/components/Modal.vue'
import PillHint from '@/components/PillHint.vue'
import HealthBand from '@/pages/workers/components/HealthBand.vue'
import PushBars from '@/pages/workers/components/PushBars.vue'
import { formatEvery, HEALTH_HINTS, HEALTH_LABELS, HEALTH_TONES, moduleName, workerAssets, type WorkerAsset } from '@/pages/workers/model/workerHealth'
import { ago, issueCounts, plural, workerIssues } from '@/pages/workers/model/workerIssues'

/** All that is known of a worker, its issues first. Closed when `worker` is `null`. */
const props = defineProps<{ worker: WorkerStatus | null; now: Date }>()
const emit = defineEmits<{ close: [] }>()

const issues = computed(() => (props.worker ? workerIssues(props.worker, props.now) : []))
const info = computed(() => props.worker?.info ?? null)
const environments = computed(() => props.worker?.declaration?.environments ?? [])

const PAGE = LIST_PAGE_SIZES[0]
const environmentPage = usePageOf(() => environments.value)
const assetPage = usePageOf(() => (props.worker ? workerAssets(props.worker) : []))

/** A page of rows the worker told all at once. A refresh can shorten them: the offset then goes back to their last page. */
function usePageOf<T>(source: () => T[]) {
  const all = computed(source)
  const asked = ref(0)
  const offset = computed({
    get: () => Math.min(asked.value, Math.max(0, Math.ceil(all.value.length / PAGE) - 1) * PAGE),
    set: value => { asked.value = value },
  })
  return reactive({ offset, total: computed(() => all.value.length), rows: computed(() => all.value.slice(offset.value, offset.value + PAGE)) })
}

watch(() => props.worker?.id, () => {
  environmentPage.offset = 0
  assetPage.offset = 0
})

/** Where an asset is set up, `null` when its environment is not declared: the aggregator prefixes its id with the worker's. */
function assetLocation(asset: WorkerAsset): RouteLocationRaw | null {
  const environment = environments.value.find(declared => declared.id === asset.environment)
  if (!environment) return null
  return workspaceLocation('environment', { id: environment.id }, { asset: `${props.worker!.id}.${asset.asset}` }, environment.workspace)
}
</script>

<template>
  <Modal :open="worker !== null" :title="worker?.id ?? ''" @close="emit('close')">
    <template v-if="worker" #head>
      <PillHint :hint="HEALTH_HINTS[worker.health]"><span class="status-chip" :class="HEALTH_TONES[worker.health]">{{ HEALTH_LABELS[worker.health] }}</span></PillHint>
    </template>
    <div v-if="worker" class="worker-details">
      <section v-if="issues.length > 0" class="worker-issues" :class="issues[0].level">
        <h4>{{ issueCounts(issues).map(count => count.label).join(', ') }}</h4>
        <dl>
          <template v-for="issue in issues" :key="issue.kind">
            <dt :class="issue.level">{{ issue.kind }}</dt>
            <dd>
              {{ issue.text }}
              <ul v-if="issue.items"><li v-for="item in issue.items" :key="item">{{ item }}</li></ul>
            </dd>
          </template>
        </dl>
      </section>
      <section><h4>Health, last 6 hours (UTC)</h4><HealthBand :worker="worker" :now="now" large /></section>
      <section><h4>Pushes, last 6 hours (UTC)</h4><PushBars :worker="worker" :now="now" large /></section>
      <div class="worker-facts">
        <section>
          <h4>Configuration</h4>
          <dl v-if="info">
            <dt>Instance</dt><dd><code class="tech-name">{{ info.instance }}</code></dd>
            <dt>Version</dt><dd><code class="tech-name">{{ info.version }}</code></dd>
            <dt>Started</dt><dd>{{ asUserDate(info.startedAt) }}</dd>
            <dt>Reported</dt><dd>{{ ago(info.at, now) }}</dd>
            <dt>Samples every</dt><dd>{{ info.heartbeat }}</dd>
            <dt>Environments</dt>
            <dd>
              <template v-if="info.environmentsFile">from <code class="tech-name">{{ info.environmentsFile }}</code></template><template v-else>no file</template>
              <template v-if="info.environmentsApi">, and its API</template>
            </dd>
          </dl>
          <p v-else>It did not tell its configuration yet: a worker older than its aggregator never does.</p>
        </section>
        <section>
          <h4>Modules{{ info?.modules.length ? `: ${info.modules.filter(module => module.active).length} active of ${info.modules.length}` : '' }}</h4>
          <ul v-if="info && info.modules.length > 0" class="worker-modules">
            <li v-for="module in info.modules" :key="module.type">
              <RouterLink :to="{ name: 'module', params: { type: module.type } }"><code class="tech-name">{{ moduleName(module.type) }}</code></RouterLink>
              <span v-if="!module.active" class="module-state disabled">Disabled</span>
              <PillHint v-else-if="!module.activeHere" hint="Its metrics are skipped when pushed: enable it in Settings > Modules"><span class="module-state pending">Not active on the aggregator</span></PillHint>
            </li>
          </ul>
          <p v-else>Unknown.</p>
        </section>
      </div>
      <DataTable :title="environmentPage.total > 0 ? plural(environmentPage.total, 'environment') : 'Environments'">
        <table v-if="environmentPage.total > 0">
          <thead><tr><th>Environment</th><th>Workspace</th></tr></thead>
          <tbody>
            <tr v-for="environment in environmentPage.rows" :key="environment.id">
              <td><RouterLink :to="workspaceLocation('environment', { id: environment.id }, undefined, environment.workspace)"><code class="tech-name">{{ environment.id }}</code></RouterLink></td>
              <td>{{ environment.workspace ?? 'Default workspace' }}</td>
            </tr>
          </tbody>
        </table>
        <div v-else class="table-empty">None declared.</div>
        <ListPager v-if="environmentPage.total > PAGE" :offset="environmentPage.offset" :shown="environmentPage.rows.length" :total="environmentPage.total" :size="PAGE" @page="environmentPage.offset = $event" />
      </DataTable>
      <DataTable :title="assetPage.total > 0 ? plural(assetPage.total, 'asset') : 'Assets'">
        <template #controls><span class="worker-scale">Series saved and lost: last 6 hours</span></template>
        <table v-if="assetPage.total > 0">
          <thead><tr><th>Asset</th><th>Environment</th><th>Module</th><th>Sampled</th><th>Saved</th><th>Lost</th><th>Last saved</th></tr></thead>
          <tbody>
            <tr v-for="asset in assetPage.rows" :key="`${asset.environment} ${asset.asset}`">
              <td><RouterLink v-if="assetLocation(asset)" :to="assetLocation(asset)!"><code class="tech-name">{{ asset.asset }}</code></RouterLink><code v-else class="tech-name">{{ asset.asset }}</code></td>
              <td>{{ asset.environment }}</td>
              <td><RouterLink :to="{ name: 'module', params: { type: asset.type } }"><code class="tech-name">{{ moduleName(asset.type) }}</code></RouterLink></td>
              <td>
                <span v-if="asset.sampling" class="worker-sampled">
                  <PillHint v-if="asset.sampling.lastAt" :hint="`${plural(asset.sampling.lastMetrics ?? 0, 'metric')} on ${asUserDate(asset.sampling.lastAt)}, sampled every ${formatEvery(asset.sampling.every)}`">{{ ago(asset.sampling.lastAt, now) }}</PillHint>
                  <PillHint v-else :hint="`Sampled every ${formatEvery(asset.sampling.every)}`">Not since it started</PillHint>
                  <span v-if="asset.sampling.stalled" class="status-chip critical">Stalled</span>
                </span>
                <template v-else>Unknown</template>
              </td>
              <td>{{ asset.pushed?.saved ?? 0 }}</td>
              <td><PillHint v-if="asset.pushed?.lost" :hint="asset.pushed.reason ?? ''"><span class="worker-late">{{ asset.pushed.lost }}</span></PillHint><template v-else>0</template></td>
              <td><PillHint v-if="asset.pushed?.lastSavedAt" :hint="asUserDate(asset.pushed.lastSavedAt)">{{ ago(asset.pushed.lastSavedAt, now) }}</PillHint><template v-else>None</template></td>
            </tr>
          </tbody>
        </table>
        <div v-else class="table-empty">{{ info?.sampling ? 'It samples no asset.' : 'Unknown: it does not tell, being older than the aggregator.' }}</div>
        <ListPager v-if="assetPage.total > PAGE" :offset="assetPage.offset" :shown="assetPage.rows.length" :total="assetPage.total" :size="PAGE" @page="assetPage.offset = $event" />
      </DataTable>
    </div>
  </Modal>
</template>
