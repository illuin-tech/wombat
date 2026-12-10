<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { displayName, type AssetInfo } from '@/domain/environment'
import { errorText } from '@/services/api/client'
import { fetchAssetHistory, type AssetHistory } from '@/services/api/environments'
import { asUserDate } from '@/services/format/formatters'
import Modal from '@/components/Modal.vue'
import NoticeCard from '@/components/NoticeCard.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import { fieldChanges, orderHistory, profileSummary } from '@/pages/environments/model/assetHistory'
import HistoryEntry from '@/pages/environments/components/HistoryEntry.vue'

/**
 * The history of an asset: the profiles it declared, each with the profiles inferred from it, and its configurations,
 * which impacts and costs are evaluated with over each period.
 */
const props = defineProps<{ environmentId: string; asset: AssetInfo | null }>()
const emit = defineEmits<{ close: [] }>()

const history = ref<AssetHistory | null>(null)
const loading = ref(false)
const error = ref<string | null>(null)

const ordered = computed(() => history.value ? orderHistory(history.value) : { profiles: [], configurations: [] })
const title = computed(() => props.asset ? `History · ${displayName(props.asset)}` : 'History')

async function load(asset: AssetInfo): Promise<void> {
  history.value = null
  error.value = null
  loading.value = true
  try {
    const loaded = await fetchAssetHistory(props.environmentId, asset.id)
    if (props.asset?.id === asset.id) history.value = loaded
  } catch (caught) {
    if (props.asset?.id === asset.id) error.value = errorText(caught)
  } finally {
    loading.value = false
  }
}

watch(() => props.asset, asset => { if (asset) void load(asset) }, { immediate: true })

/** What changed from the period before the one at `index` of a list newest first, `null` for the first one recorded */
function changesAt<T>(periods: T[], index: number, value: (period: T) => unknown) {
  return index + 1 < periods.length ? fieldChanges(value(periods[index + 1]), value(periods[index])) : null
}

function periodCount(count: number): string {
  return `${count} period${count === 1 ? '' : 's'}`
}

function dates(period: { validFrom: string; validTo: string | null }): string {
  return `${asUserDate(period.validFrom)} → ${period.validTo ? asUserDate(period.validTo) : 'now'}`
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
        <p class="form-hint">
          Impacts and costs are evaluated, over each period, with the profile and the configuration the asset had then.
        </p>

        <section class="asset-history-section" aria-labelledby="assetHistoryProfiles">
          <header class="asset-history-section-head">
            <h3 id="assetHistoryProfiles" class="asset-history-section-title">Profiles</h3>
            <span class="status-chip">{{ periodCount(ordered.profiles.length) }}</span>
            <p class="form-hint">A profile left to infer (e.g. from a cluster's nodes) is recorded periodically, under the declared profile it was inferred from.</p>
          </header>
          <p v-if="ordered.profiles.length === 0" class="form-hint asset-history-empty">No profile recorded.</p>
          <ol v-else class="asset-history-list">
            <li v-for="(profile, index) in ordered.profiles" :key="profile.id" class="asset-history-item">
              <div class="asset-history-item-head">
                <span v-if="profile.validTo === null" class="status-chip good">Current</span>
                <span class="asset-history-date">{{ dates(profile) }}</span>
              </div>
              <HistoryEntry
                :summary="profileSummary(profile.profile)"
                :value="profile.profile"
                :changes="changesAt(ordered.profiles, index, period => period.profile)"
              />
              <ol v-if="profile.inferred.length" class="asset-history-list asset-history-inferred" aria-label="Inferred from it">
                <li v-for="(inferred, inferredIndex) in profile.inferred" :key="inferred.id" class="asset-history-item inferred">
                  <div class="asset-history-item-head">
                    <span class="status-chip" :class="{ good: inferred.validTo === null }">Inferred{{ inferred.validTo === null ? ' · current' : '' }}</span>
                    <code class="tech-name" title="The format its module recorded it in">{{ inferred.format }}</code>
                    <span class="asset-history-date">{{ dates(inferred) }}</span>
                  </div>
                  <HistoryEntry
                    :summary="profileSummary(inferred.profile)"
                    :value="inferred.profile"
                    :changes="changesAt(profile.inferred, inferredIndex, period => period.profile)"
                  />
                </li>
              </ol>
            </li>
          </ol>
        </section>

        <section class="asset-history-section" aria-labelledby="assetHistoryConfigurations">
          <header class="asset-history-section-head">
            <h3 id="assetHistoryConfigurations" class="asset-history-section-title">Configurations</h3>
            <span class="status-chip">{{ periodCount(ordered.configurations.length) }}</span>
            <p class="form-hint">What the asset's modules read when resolving its activity, e.g. the namespaces of a cluster or the scope of a usage API.</p>
          </header>
          <p v-if="ordered.configurations.length === 0" class="form-hint asset-history-empty">Its modules read no configuration.</p>
          <ol v-else class="asset-history-list">
            <li v-for="(configuration, index) in ordered.configurations" :key="configuration.id" class="asset-history-item">
              <div class="asset-history-item-head">
                <span v-if="configuration.validTo === null" class="status-chip good">Current</span>
                <span class="asset-history-date">{{ dates(configuration) }}</span>
              </div>
              <HistoryEntry
                :summary="profileSummary(configuration.configuration)"
                :value="configuration.configuration"
                :changes="changesAt(ordered.configurations, index, period => period.configuration)"
              />
            </li>
          </ol>
        </section>
      </template>
    </div>
  </Modal>
</template>
