<script setup lang="ts">
import { computed, onMounted, ref, shallowRef } from 'vue'
import { useIntervalFn } from '@vueuse/core'
import { errorText } from '@/services/api/client'
import type { WorkerHealth } from '@/domain/worker'
import { fetchWorkers, type WorkerStatus } from '@/services/api/workers'
import { useAppInfo } from '@/services/auth/session'
import { useAsync } from '@/services/tools/useAsync'
import NoticeCard from '@/components/NoticeCard.vue'
import PageHead from '@/layout/PageHead.vue'
import WorkerTable from '@/pages/workers/components/WorkerTable.vue'
import { HEALTH_LABELS, HEALTH_TONES, healthCounts } from '@/pages/workers/model/workerHealth'

/** Workers declare every minute: refreshing more often would show nothing new. */
const REFRESH_MS = 30_000

const { appInfo } = useAppInfo()
const listing = useAsync(fetchWorkers)
/** The last list fetched, `null` before the first one: a failed refresh keeps it. */
const workers = shallowRef<WorkerStatus[] | null>(null)
const counts = computed(() => healthCounts(workers.value ?? []))
/** The statuses picked in the summary: all the workers show while none is, or when no worker is left in those picked. */
const picked = ref(new Set<WorkerHealth>())
const only = computed(() => counts.value.map(entry => entry.health).filter(health => picked.value.has(health)))
const loading = computed(() => !workers.value && !listing.error.value)

async function refresh(): Promise<void> {
  workers.value = (await listing.run()) ?? workers.value
}

function pick(health: WorkerHealth): void {
  if (!picked.value.delete(health)) picked.value.add(health)
}

onMounted(refresh)
useIntervalFn(refresh, REFRESH_MS)
</script>

<template>
  <div class="main">
    <PageHead title="Workers">The workers calling this aggregator: what they run, the environments they declare and the metrics they push.</PageHead>
    <NoticeCard v-if="listing.error.value" title="Workers error" tone="error">{{ errorText(listing.error.value) }}</NoticeCard>
    <div v-if="counts.length > 0" class="worker-summary" role="group" aria-label="Show the workers of a status only">
      <button v-for="entry in counts" :key="entry.health" type="button" class="status-chip" :class="HEALTH_TONES[entry.health]" :aria-pressed="only.includes(entry.health)" @click="pick(entry.health)">{{ entry.count }} {{ HEALTH_LABELS[entry.health].toLowerCase() }}</button>
    </div>
    <WorkerTable v-if="workers || loading" :workers="workers ?? []" :only="only" :loading="loading" :aggregator-version="appInfo?.version" />
    <dl class="worker-notes">
      <div><dt>Status</dt><dd>A worker calls every minute. It is late after 3 minutes without a call, silent after 15, and forgotten after 7 days.</dd></div>
      <div><dt>Restarts</dt><dd>This list is kept in memory: after the aggregator restarts, a worker shows up again at its next declaration.</dd></div>
      <div><dt>Alerting</dt><dd><code>/q/metrics</code> serves <code>wombat_worker_declaration_age_seconds</code> and <code>wombat_worker_push_age_seconds</code> for each worker.</dd></div>
    </dl>
  </div>
</template>
