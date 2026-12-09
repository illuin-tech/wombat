<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { displayName, type AssetInfo } from '@/domain/environment'
import { errorText } from '@/services/api/client'
import { fetchAssetHistory, type AssetHistory } from '@/services/api/environments'
import { asUserDate } from '@/services/format/formatters'
import Modal from '@/components/Modal.vue'
import NoticeCard from '@/components/NoticeCard.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import { orderHistory, profileSummary } from '@/pages/environments/model/assetHistory'

/**
 * The history of an asset: the profiles it declared and its configurations, which impacts and costs are evaluated with
 * over each period.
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

        <section class="asset-history-section">
          <div class="chart-title">Profiles</div>
          <p class="form-hint">A profile left to infer (e.g. from a cluster's nodes) is inferred as the asset is now, for every period.</p>
          <p v-if="ordered.profiles.length === 0" class="form-hint">No profile recorded.</p>
          <ol v-else class="asset-history-list">
            <li v-for="profile in ordered.profiles" :key="profile.id" class="asset-history-item">
              <div class="asset-history-item-head">
                <span class="status-chip" :class="{ good: profile.validTo === null }">Declared{{ profile.validTo === null ? ' · current' : '' }}</span>
                <span class="asset-history-date">{{ dates(profile) }}</span>
              </div>
              <details>
                <summary>{{ profileSummary(profile.profile) }}</summary>
                <pre class="asset-history-json">{{ JSON.stringify(profile.profile, null, 2) }}</pre>
              </details>
            </li>
          </ol>
        </section>

        <section class="asset-history-section">
          <div class="chart-title">Configurations</div>
          <p class="form-hint">What the asset's modules read when resolving its activity, e.g. the namespaces of a cluster or the scope of a usage API.</p>
          <p v-if="ordered.configurations.length === 0" class="form-hint">Its modules read no configuration.</p>
          <ol v-else class="asset-history-list">
            <li v-for="configuration in ordered.configurations" :key="configuration.id" class="asset-history-item">
              <div class="asset-history-item-head">
                <span class="status-chip" :class="{ good: configuration.validTo === null }">Configuration{{ configuration.validTo === null ? ' · current' : '' }}</span>
                <span class="asset-history-date">{{ dates(configuration) }}</span>
              </div>
              <details>
                <summary>{{ profileSummary(configuration.configuration) }}</summary>
                <pre class="asset-history-json">{{ JSON.stringify(configuration.configuration, null, 2) }}</pre>
              </details>
            </li>
          </ol>
        </section>
      </template>
    </div>
  </Modal>
</template>
