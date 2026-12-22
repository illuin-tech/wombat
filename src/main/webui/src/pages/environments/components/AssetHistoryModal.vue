<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { displayName, type AssetInfo } from '@/domain/environment'
import { errorText } from '@/services/api/client'
import { fetchAssetHistory, type AssetHistoryEntry } from '@/services/api/environments'
import { asUserDate } from '@/services/format/formatters'
import Modal from '@/components/Modal.vue'
import NoticeCard from '@/components/NoticeCard.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import { changeSummary } from '@/pages/environments/model/assetHistory'
import HistoryEntry from '@/pages/environments/components/HistoryEntry.vue'

/** The history of an asset: the changes to its definition, its profile and settings among them, newest first. */
const props = defineProps<{ environmentId: string; asset: AssetInfo | null }>()
const emit = defineEmits<{ close: [] }>()

const history = ref<AssetHistoryEntry[] | null>(null)
const loading = ref(false)
const error = ref<string | null>(null)

const newestFirst = computed(() => [...(history.value ?? [])].reverse())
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
</script>

<template>
  <Modal :open="asset !== null" :title="title" @close="emit('close')">
    <div class="asset-history">
      <NoticeCard v-if="error" title="The history could not be loaded" tone="error">{{ error }}</NoticeCard>
      <div v-else-if="loading" class="asset-history-loading">
        <SkeletonBlock v-for="row in 4" :key="row" width="100%" height="40px" />
      </div>

      <template v-else>
        <p class="form-hint">Impacts and costs are evaluated, over each period, with the profile and the settings the asset had then.</p>
        <section class="asset-history-section" aria-label="Changes">
          <p v-if="newestFirst.length === 0" class="form-hint asset-history-empty">No change recorded.</p>
          <ol v-else class="asset-history-list">
            <li v-for="(entry, index) in newestFirst" :key="`${entry.changedAt}-${index}`" class="asset-history-item">
              <div class="asset-history-item-head">
                <span v-if="index === 0 && entry.action !== 'DELETE'" class="status-chip good">Current</span>
                <span class="asset-history-date">{{ asUserDate(entry.changedAt) }}</span>
              </div>
              <HistoryEntry
                :summary="changeSummary(entry)"
                :value="entry.snapshot.data"
                :changes="index + 1 < newestFirst.length ? entry.changes : null"
              />
            </li>
          </ol>
        </section>
      </template>
    </div>
  </Modal>
</template>
