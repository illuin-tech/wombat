<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { useIntervalFn } from '@vueuse/core'
import { errorText } from '@/services/api/client'
import { fetchWorkers } from '@/services/api/workers'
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
const workers = computed(() => listing.data.value ?? [])
const counts = computed(() => healthCounts(workers.value))
const loading = computed(() => !listing.data.value && !listing.error.value)

onMounted(() => listing.run())
useIntervalFn(() => listing.run(), REFRESH_MS)
</script>

<template>
  <div class="main">
    <PageHead title="Workers">
      The workers which called this aggregator since it started: what they run, the environments they declare and the metrics they push.
      A worker reports its info and declares its environments every minute, and pushes its metrics only when it sampled something:
      it is late after 3 minutes without a call, and silent after 15. This is kept in memory, so after a restart a worker shows up again at its next declaration.
      Each worker's ages are also served on <code>/q/metrics</code> as <code>wombat_worker_declaration_age_seconds</code>
      and <code>wombat_worker_push_age_seconds</code>, to alert on.
    </PageHead>
    <NoticeCard v-if="listing.error.value" title="Workers error" tone="error">{{ errorText(listing.error.value) }}</NoticeCard>
    <div v-if="counts.length > 0" class="worker-summary" aria-label="Workers by status">
      <span v-for="entry in counts" :key="entry.health" class="status-chip" :class="HEALTH_TONES[entry.health]">{{ entry.count }} {{ HEALTH_LABELS[entry.health].toLowerCase() }}</span>
    </div>
    <WorkerTable :workers="workers" :loading="loading" :aggregator-version="appInfo?.version" />
  </div>
</template>

<style scoped>
.worker-summary { display: flex; gap: 8px; flex-wrap: wrap; margin-bottom: 12px; }
</style>
