<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter, type LocationQueryRaw } from 'vue-router'
import { errorText } from '@/services/api/client'
import { browseTerms, fetchGlossary, fetchTermEntry, fetchVocabularies } from '@/services/api/terms'
import { useAsync } from '@/services/tools/useAsync'
import DataTable from '@/components/DataTable.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import PageHead from '@/layout/PageHead.vue'
import MetadataTags from '@/pages/encyclopaedia/components/MetadataTags.vue'
import TermDetails from '@/pages/encyclopaedia/components/TermDetails.vue'
import { PAGE_SIZE, pageText, queryValue, termType } from '@/pages/encyclopaedia/model/encyclopaedia'

const route = useRoute()
const router = useRouter()
const listing = useAsync(browseTerms)
const vocabularies = useAsync(fetchVocabularies)
const details = useAsync(fetchTermEntry)
/* Without the glossary, metadata keeps its vocabulary's order and no key has a description */
const glossary = useAsync(fetchGlossary)

const format = computed(() => String(route.params.format))
const glossaryKeys = computed(() => (glossary.data.value ?? []).filter(key => key.format === format.value))
const type = computed(() => termType(format.value))
const query = computed(() => queryValue(route.query, 'q'))
const vocabulary = computed(() => queryValue(route.query, 'vocabulary'))
const offset = computed(() => Math.max(0, Number(queryValue(route.query, 'offset')) || 0))
/* The selected entry is in the query, so that a link opens it */
const selected = computed(() => queryValue(route.query, 'term'))
const search = ref(query.value)
const vocabularyOptions = computed(() => (vocabularies.data.value ?? []).filter(state => (state.counts[format.value] ?? 0) > 0))
const selectedModule = computed(() => vocabularies.data.value?.find(state => state.vocabulary === details.data.value?.vocabulary)?.module ?? null)
const total = computed(() => listing.data.value?.total ?? 0)
const shown = computed(() => listing.data.value?.entries ?? [])
const skeletonRows = [0, 1, 2, 3, 4]
let searchTimer: ReturnType<typeof setTimeout> | undefined

function navigate(changes: LocationQueryRaw): void {
  const next: LocationQueryRaw = { ...route.query, ...changes }
  for (const key of Object.keys(next)) if (next[key] === '' || next[key] === null || next[key] === undefined) delete next[key]
  void router.replace({ query: next })
}

watch(search, (value) => {
  clearTimeout(searchTimer)
  searchTimer = setTimeout(() => navigate({ q: value.trim(), offset: null }), 200)
})

/* A link to a term changes the query: the search box follows it */
watch(query, (value) => {
  if (value !== search.value.trim()) search.value = value
})

watch([format, query, vocabulary, offset], () => {
  void listing.run({ format: format.value, vocabulary: vocabulary.value, query: query.value, offset: offset.value, limit: PAGE_SIZE })
}, { immediate: true })

watch([format, selected], () => {
  if (selected.value) void details.run(format.value, selected.value)
}, { immediate: true })

onMounted(() => {
  void vocabularies.run()
  void glossary.run()
})
onBeforeUnmount(() => clearTimeout(searchTimer))
</script>

<template>
  <div class="main">
    <nav class="encyclopaedia-breadcrumb" aria-label="Breadcrumb">
      <RouterLink :to="{ name: 'encyclopaedia' }">Encyclopaedia</RouterLink>
      <span aria-hidden="true">›</span>
      <span>{{ type?.label ?? format }}</span>
    </nav>
    <PageHead :title="type?.label ?? 'Unknown type'" :description="type ? `${total.toLocaleString('en-US')} terms` : `No term has the format ${format}.`" />

    <div v-if="listing.error.value" class="form-error" role="alert">{{ errorText(listing.error.value) }}</div>

    <div v-if="type" class="encyclopaedia-browse">
      <DataTable :title="type.label">
        <template #controls>
          <input v-model="search" type="search" class="search-input" placeholder="Key or name" aria-label="Search by key or name" id="termSearch" />
          <select
            class="search-input"
            aria-label="Vocabulary"
            id="vocabularyFilter"
            :value="vocabulary"
            @change="navigate({ vocabulary: ($event.target as HTMLSelectElement).value, offset: null })"
          >
            <option value="">All vocabularies</option>
            <option v-for="state in vocabularyOptions" :key="state.vocabulary" :value="state.vocabulary">{{ state.vocabulary }}</option>
          </select>
        </template>
        <table class="record-table">
          <thead><tr><th>Key</th><th>Vocabulary</th><th>Name</th><th class="term-metadata">Metadata</th></tr></thead>
          <tbody>
            <template v-if="listing.loading.value && !listing.data.value">
              <tr v-for="row in skeletonRows" :key="row">
                <td v-for="cell in 4" :key="cell" :class="{ 'term-metadata': cell === 4 }"><SkeletonBlock :width="cell === 1 ? '160px' : '64px'" height="12px" /></td>
              </tr>
            </template>
            <tr
              v-for="entry in shown"
              v-else
              :key="entry.term"
              class="record-row"
              :class="{ selected: entry.term === selected }"
              tabindex="0"
              :aria-current="entry.term === selected ? 'true' : undefined"
              @click="navigate({ term: entry.term })"
              @keydown.enter="navigate({ term: entry.term })"
            >
              <td><span class="term-key">{{ entry.key }}</span></td>
              <td><span class="vocabulary-tag">{{ entry.vocabulary }}</span></td>
              <td>{{ entry.name }}</td>
              <td class="term-metadata"><MetadataTags :metadata="entry.metadata" :glossary="glossaryKeys" /></td>
            </tr>
          </tbody>
        </table>
        <div v-if="listing.data.value && total === 0" class="table-empty">No term matches.</div>
        <div v-if="total > 0" class="encyclopaedia-pager">
          <span>{{ pageText(offset, shown.length, total) }}</span>
          <span class="encyclopaedia-pager-buttons">
            <button class="btn-reset" type="button" :disabled="offset === 0" @click="navigate({ offset: Math.max(0, offset - PAGE_SIZE) || null })">Previous</button>
            <button class="btn-reset" type="button" :disabled="offset + PAGE_SIZE >= total" @click="navigate({ offset: offset + PAGE_SIZE })">Next</button>
          </span>
        </div>
      </DataTable>

      <TermDetails
        v-if="selected"
        :entry="details.data.value"
        :type-label="type.label"
        :module="selectedModule"
        :loading="details.loading.value"
        :error="details.error.value"
        :glossary="glossaryKeys"
        @close="navigate({ term: null })"
      />
      <p v-else class="term-details term-details-empty page-desc">Select a key to see what its vocabulary says about it.</p>
    </div>
  </div>
</template>
