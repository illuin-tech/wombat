<script setup lang="ts">
import { computed, ref, shallowRef } from 'vue'
import { useIntervalFn } from '@vueuse/core'
import { FAMILY_HINTS, FAMILY_ORDER } from '@/domain/assetTypeDisplay'
import type { WorkerHealth, WorkerStatus } from '@/domain/worker'
import { asUserDate } from '@/services/format/formatters'
import AssetTypeTag from '@/components/AssetTypeTag.vue'
import DataTable from '@/components/DataTable.vue'
import PillHint from '@/components/PillHint.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import WorkerChip from '@/components/WorkerChip.vue'
import HealthBand from '@/pages/workers/components/HealthBand.vue'
import PushBars from '@/pages/workers/components/PushBars.vue'
import WorkerDetailsModal from '@/pages/workers/components/WorkerDetailsModal.vue'
import { HEALTH_HINTS, HEALTH_LABELS, HEALTH_TONES, versionDiffers } from '@/pages/workers/model/workerHealth'
import { ago, plural, workerIssues } from '@/pages/workers/model/workerIssues'

/** `only` keeps the workers of these statuses, unless empty. `aggregatorVersion` flags the workers running another version. */
const props = defineProps<{ workers: WorkerStatus[]; only?: WorkerHealth[]; loading?: boolean; aggregatorVersion?: string | null }>()
/* Ages tick between two refreshes of the list */
const now = shallowRef(new Date())
useIntervalFn(() => { now.value = new Date() }, 5000)
const opened = ref<string | null>(null)
/* Found again at each refresh, so that the details follow it, and among all: they stay open when its status changes */
const openedWorker = computed(() => props.workers.find(worker => worker.id === opened.value) ?? null)

const rows = computed(() => props.workers.filter(worker => !props.only?.length || props.only.includes(worker.health)).map(worker => {
  const counts = worker.declaration?.families ?? {}
  return {
    worker,
    issues: workerIssues(worker, now.value).length,
    families: FAMILY_ORDER.filter(family => (counts[family] ?? 0) > 0).map(family => ({ family, count: counts[family]! })),
  }
}))
</script>

<template>
  <DataTable title="Workers">
    <template #controls><span class="worker-scale">Health and pushes: last 6 hours (UTC)</span></template>
    <ul v-if="loading" class="worker-rows" aria-label="Loading">
      <li v-for="row in 3" :key="row" class="worker-row">
        <SkeletonBlock width="60%" height="40px" /><SkeletonBlock width="80%" height="40px" /><SkeletonBlock width="100%" height="40px" />
      </li>
    </ul>
    <ul v-else class="worker-rows">
      <li v-for="{ worker, issues, families } in rows" :key="worker.id" class="worker-row" :class="{ inactive: worker.health === 'SILENT' }">
        <div class="worker-identity">
          <PillHint :hint="worker.info ? `${worker.id}, on ${worker.info.instance}` : worker.id"><WorkerChip :worker="worker.id" /></PillHint>
          <div class="worker-states">
            <PillHint :hint="HEALTH_HINTS[worker.health]"><span class="status-chip" :class="HEALTH_TONES[worker.health]">{{ HEALTH_LABELS[worker.health] }}</span></PillHint>
            <button v-if="issues > 0" type="button" class="worker-issue-count" aria-haspopup="dialog" @click="opened = worker.id">{{ plural(issues, 'issue') }}</button>
          </div>
          <div class="worker-runs">
            <template v-if="worker.info">
              <code>{{ worker.info.version }}</code>
              <PillHint v-if="versionDiffers(worker, aggregatorVersion)" :hint="`The aggregator runs ${aggregatorVersion}`"><span class="status-chip warn">Differs</span></PillHint>
              <span class="worker-instance">{{ worker.info.instance }}</span>
            </template>
            <PillHint v-else hint="It did not tell its info yet, e.g. a worker older than its aggregator">Unknown version</PillHint>
          </div>
        </div>
        <dl class="worker-activity">
          <dt>Contact</dt>
          <dd><PillHint :hint="asUserDate(worker.lastContactAt)">{{ ago(worker.lastContactAt, now) }}</PillHint></dd>
          <dt>Declared</dt>
          <template v-if="worker.declaration">
            <dd><PillHint :hint="asUserDate(worker.declaration.at)">{{ ago(worker.declaration.at, now) }}</PillHint></dd>
            <dd class="worker-what">
              {{ plural(worker.declaration.environments.length, 'environment') }}<template v-if="worker.declaration.assets === 0">, no asset</template>
              <PillHint v-for="entry in families" :key="entry.family" :hint="FAMILY_HINTS[entry.family]"><AssetTypeTag :family="entry.family" :count="entry.count" /></PillHint>
            </dd>
          </template>
          <dd v-else class="worker-never">None accepted yet</dd>
          <dt>Pushed</dt>
          <template v-if="worker.push">
            <dd><PillHint :hint="asUserDate(worker.push.at)">{{ ago(worker.push.at, now) }}</PillHint></dd>
            <dd class="worker-what">
              <PillHint hint="Each metric of an asset, e.g. the CPU of a container, aggregated over the worker's window">{{ worker.push.saved }} series saved</PillHint>
              <span v-if="worker.push.skipped > 0" class="worker-lost">{{ worker.push.skipped }} skipped</span>
            </dd>
          </template>
          <dd v-else class="worker-never">None yet: a worker only pushes once it sampled something</dd>
        </dl>
        <div class="worker-history">
          <HealthBand :worker="worker" :now="now" />
          <PushBars :worker="worker" :now="now" />
        </div>
        <button type="button" class="btn-link-inline worker-open" aria-haspopup="dialog" @click="opened = worker.id">Details</button>
      </li>
    </ul>
    <div v-if="!loading && workers.length === 0" class="table-empty">
      No worker called this aggregator since it started. A worker declares its environments every minute.
    </div>
    <WorkerDetailsModal :worker="openedWorker" :now="now" @close="opened = null" />
  </DataTable>
</template>
