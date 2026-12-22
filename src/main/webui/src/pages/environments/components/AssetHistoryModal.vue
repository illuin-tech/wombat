<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { displayName, type AssetInfo } from '@/domain/environment'
import { errorText, type Paged } from '@/services/api/client'
import { fetchAssetHistory, fetchResolvedProfiles, type AssetHistoryEntry, type ResolvedProfileEntry } from '@/services/api/environments'
import { asUserDate } from '@/services/format/formatters'
import { LIST_PAGE_SIZES } from '@/services/tools/usePage'
import ListPager from '@/components/ListPager.vue'
import Modal from '@/components/Modal.vue'
import NoticeCard from '@/components/NoticeCard.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import { changeSummary, resolvedSummary } from '@/pages/environments/model/assetHistory'
import HistoryEntry from '@/pages/environments/components/HistoryEntry.vue'

type View = 'declared' | 'resolved'

/**
 * The histories of an asset, newest first and a page at a time: the changes made to its definition, and, for an asset
 * leaving its profile to infer, the profiles resolved from it, behind a switch.
 */
const props = defineProps<{ environmentId: string; asset: AssetInfo | null }>()
const emit = defineEmits<{ close: [] }>()

const VIEWS: { value: View; label: string }[] = [{ value: 'declared', label: 'Declared' }, { value: 'resolved', label: 'Resolved' }]
const PAGE_SIZE = LIST_PAGE_SIZES[0]

const view = ref<View>('declared')
const offset = ref(0)
const size = ref<number>(PAGE_SIZE)
const declared = ref<Paged<AssetHistoryEntry> | null>(null)
const resolved = ref<Paged<ResolvedProfileEntry> | null>(null)
const loading = ref(false)
const error = ref<string | null>(null)
/* The last load started: a slower one started before it does not overwrite it */
let latest = 0

const inferable = computed(() => props.asset?.inferredProfile === true)
const title = computed(() => props.asset ? `History · ${displayName(props.asset)}` : 'History')
const page = computed(() => view.value === 'declared' ? declared.value : resolved.value)

async function load(): Promise<void> {
  const asset = props.asset
  if (!asset)
    return
  const request = ++latest
  const slice = { offset: offset.value, limit: size.value }
  error.value = null
  loading.value = true
  try {
    if (view.value === 'declared') {
      const loaded = await fetchAssetHistory(props.environmentId, asset.id, slice)
      if (request === latest) declared.value = loaded
    } else {
      const loaded = await fetchResolvedProfiles(props.environmentId, asset.id, slice)
      if (request === latest) resolved.value = loaded
    }
  } catch (caught) {
    if (request === latest) error.value = errorText(caught)
  } finally {
    if (request === latest) loading.value = false
  }
}

function show(next: View): void {
  if (view.value === next)
    return
  view.value = next
  offset.value = 0
  void load()
}

function turn(next: number): void {
  offset.value = next
  void load()
}

function resize(next: number): void {
  size.value = next
  offset.value = 0
  void load()
}

/** Whether the change at `index` of the page is the first one recorded, which has nothing before it. */
function first(index: number): boolean {
  return declared.value !== null && offset.value + index + 1 >= declared.value.total
}

watch(() => props.asset, asset => {
  view.value = 'declared'
  offset.value = 0
  declared.value = null
  resolved.value = null
  if (asset) void load()
}, { immediate: true })
</script>

<template>
  <Modal :open="asset !== null" :title="title" @close="emit('close')">
    <div class="asset-history">
      <div class="asset-history-intro">
        <p v-if="inferable" class="form-hint">
          <strong>Declared</strong>: changes to the profile configuration.<br />
          <strong>Resolved</strong>: profiles resolved from it over time.
        </p>
        <p v-else class="form-hint">Changes to the profile configuration.</p>
        <div v-if="inferable" class="chart-pills" role="group" aria-label="History shown">
          <button
            v-for="candidate in VIEWS"
            :key="candidate.value"
            type="button"
            class="chart-pill"
            :class="{ active: view === candidate.value }"
            :aria-pressed="view === candidate.value"
            @click="show(candidate.value)"
          >{{ candidate.label }}</button>
        </div>
      </div>

      <NoticeCard v-if="error" title="The history could not be loaded" tone="error">{{ error }}</NoticeCard>
      <div v-else-if="loading && page === null" class="asset-history-loading">
        <SkeletonBlock v-for="row in 4" :key="row" width="100%" height="40px" />
      </div>

      <template v-else-if="page !== null">
        <section v-if="view === 'declared' && declared" class="asset-history-section" aria-label="Changes">
          <p v-if="declared.rows.length === 0" class="form-hint asset-history-empty">No change recorded.</p>
          <ol v-else class="asset-history-list">
            <li v-for="(entry, index) in declared.rows" :key="`${entry.changedAt}-${index}`" class="asset-history-item">
              <div class="asset-history-item-head">
                <span v-if="offset === 0 && index === 0 && entry.action !== 'DELETE'" class="status-chip good">Current</span>
                <span class="asset-history-date">{{ asUserDate(entry.changedAt) }}</span>
              </div>
              <HistoryEntry
                :summary="changeSummary(entry)"
                :value="entry.snapshot.data"
                :changes="first(index) ? null : entry.changes"
                :expanded="offset === 0 && index === 0"
              />
            </li>
          </ol>
        </section>

        <section v-else-if="view === 'resolved' && resolved" class="asset-history-section" aria-label="Resolved profiles">
          <p v-if="resolved.rows.length === 0" class="form-hint asset-history-empty">
            Nothing resolved yet: the profile is resolved each time the asset is polled.
          </p>
          <ol v-else class="asset-history-list">
            <li v-for="(entry, index) in resolved.rows" :key="`${entry.validFrom}-${index}`" class="asset-history-item">
              <div class="asset-history-item-head">
                <span v-if="offset === 0 && index === 0 && entry.profile !== null" class="status-chip good">Current</span>
                <span class="asset-history-date">Since {{ asUserDate(entry.validFrom) }}</span>
                <span v-if="entry.origin" class="status-chip profile-origin" :title="entry.origin.description">{{ entry.origin.label }}</span>
              </div>
              <p v-if="entry.profile === null" class="form-hint asset-history-gap">{{ resolvedSummary(entry) }}</p>
              <template v-else>
                <HistoryEntry
                  :summary="resolvedSummary(entry)"
                  :value="entry.profile"
                  :changes="entry.changes"
                  :expanded="offset === 0 && index === 0"
                  noun="profile"
                  first-text="The first one resolved since the declared profile was set."
                />
                <ul v-if="entry.warnings.length > 0" class="asset-history-warnings" aria-label="What was assumed">
                  <li v-for="warning in entry.warnings" :key="warning">{{ warning }}</li>
                </ul>
              </template>
            </li>
          </ol>
        </section>

        <ListPager :offset="offset" :shown="page.rows.length" :total="page.total" :size="size" :sizes="LIST_PAGE_SIZES" @page="turn" @size="resize" />
      </template>
    </div>
  </Modal>
</template>
