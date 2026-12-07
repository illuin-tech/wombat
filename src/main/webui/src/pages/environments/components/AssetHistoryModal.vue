<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { displayName, type AssetInfo } from '@/domain/environment'
import { errorText } from '@/services/api/client'
import {
  fetchAssetConfigHistory,
  fetchAssetProfileHistory,
  type AssetConfigChange,
  type AssetProfilePeriod,
} from '@/services/api/environments'
import { asUserDate } from '@/services/format/formatters'
import Modal from '@/components/Modal.vue'
import NoticeCard from '@/components/NoticeCard.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import {
  configChangeEntries,
  orderProfilePeriods,
  profileClassName,
  profileSummary,
  type ConfigChangeEntry,
} from '@/pages/environments/model/assetHistory'

/** The history of an asset: the profiles it had over time, then every recorded change of its configuration. */
const props = defineProps<{ environmentId: string; asset: AssetInfo | null }>()
const emit = defineEmits<{ close: [] }>()

const periods = ref<AssetProfilePeriod[] | null>(null)
const changes = ref<AssetConfigChange[] | null>(null)
const loading = ref(false)
const error = ref<string | null>(null)

const orderedPeriods = computed(() => orderProfilePeriods(periods.value ?? []))
const entries = computed(() => configChangeEntries(changes.value ?? []))
const title = computed(() => props.asset ? `History · ${displayName(props.asset)}` : 'History')

async function load(asset: AssetInfo): Promise<void> {
  periods.value = null
  changes.value = null
  error.value = null
  loading.value = true
  try {
    const [loadedPeriods, loadedChanges] = await Promise.all([
      fetchAssetProfileHistory(props.environmentId, asset.id),
      fetchAssetConfigHistory(props.environmentId, asset.id),
    ])
    if (props.asset?.id !== asset.id) return
    periods.value = loadedPeriods
    changes.value = loadedChanges
  } catch (caught) {
    if (props.asset?.id === asset.id) error.value = errorText(caught)
  } finally {
    loading.value = false
  }
}

watch(() => props.asset, asset => { if (asset) void load(asset) }, { immediate: true })

const ACTIONS: Record<ConfigChangeEntry['action'], string> = { CREATE: 'Created', UPDATE: 'Updated', DELETE: 'Deleted' }

function actionLabel(entry: ConfigChangeEntry): string {
  return entry.recreated ? 'Re-created' : ACTIONS[entry.action]
}
</script>

<template>
  <Modal :open="asset !== null" :title="title" @close="emit('close')">
    <div class="asset-history">
      <NoticeCard v-if="error" title="The history could not be loaded" tone="error">{{ error }}</NoticeCard>
      <div v-else-if="loading" class="asset-history-loading">
        <SkeletonBlock v-for="row in 4" :key="row" width="100%" height="40px" />
      </div>

      <template v-else>
        <section class="asset-history-section">
          <div class="chart-title">Profiles</div>
          <p class="form-hint">
            Impacts and costs are evaluated, over each period, with the profile it had. Inferred profiles are recorded
            every 10 minutes, under the declared profile they were inferred from.
          </p>
          <p v-if="orderedPeriods.length === 0" class="form-hint">No profile recorded.</p>
          <ol v-else class="asset-history-list">
            <li v-for="period in orderedPeriods" :key="period.id" class="asset-history-item" :class="{ inferred: period.kind === 'INFERRED' }">
              <div class="asset-history-item-head">
                <span class="status-chip" :class="{ good: period.validTo === null }">
                  {{ period.kind === 'DECLARED' ? 'Declared' : 'Inferred' }}{{ period.validTo === null ? ' · current' : '' }}
                </span>
                <code v-if="profileClassName(period.profileClass)" class="tech-name" :title="period.profileClass ?? undefined">{{ profileClassName(period.profileClass) }}</code>
                <span class="asset-history-date">{{ asUserDate(period.validFrom) }} → {{ period.validTo ? asUserDate(period.validTo) : 'now' }}</span>
              </div>
              <details>
                <summary>{{ profileSummary(period.profile) }}</summary>
                <pre class="asset-history-json">{{ JSON.stringify(period.profile, null, 2) }}</pre>
              </details>
            </li>
          </ol>
        </section>

        <section class="asset-history-section">
          <div class="chart-title">Configuration changes</div>
          <p v-if="entries.length === 0" class="form-hint">No change recorded.</p>
          <ol v-else class="asset-history-list">
            <li v-for="entry in entries" :key="entry.changedAt + entry.action" class="asset-history-item">
              <div class="asset-history-item-head">
                <span class="status-chip" :class="{ bad: entry.action === 'DELETE' }">{{ actionLabel(entry) }}</span>
                <span class="asset-history-date">{{ asUserDate(entry.changedAt) }}</span>
              </div>
              <ul v-if="entry.fields.length" class="asset-history-fields">
                <li v-for="field in entry.fields" :key="field.path">
                  <code class="asset-history-path">{{ field.path }}</code>
                  <span class="asset-history-before">{{ field.before ?? '—' }}</span>
                  <span aria-hidden="true">→</span>
                  <span class="asset-history-after">{{ field.after ?? '—' }}</span>
                </li>
              </ul>
              <p v-else-if="entry.action === 'UPDATE'" class="form-hint">No change to its configuration, e.g. taken over by another declaration.</p>
            </li>
          </ol>
        </section>
      </template>
    </div>
  </Modal>
</template>
