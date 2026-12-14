<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter, type LocationQueryRaw } from 'vue-router'
import { isWombat } from '@/domain/term'
import { errorText } from '@/services/api/client'
import { browseTerms, fetchNeighbours, fetchGlossary, fetchTermEntry, fetchVocabularies } from '@/services/api/terms'
import { fetchAnchorGraph } from '@/services/api/termReconciliation'
import { useAsync } from '@/services/tools/useAsync'
import DataTable from '@/components/DataTable.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import PageHead from '@/layout/PageHead.vue'
import TermDetails from '@/pages/encyclopaedia/components/TermDetails.vue'
import { PAGE_SIZE, queryValue, sortOptions, termType } from '@/pages/encyclopaedia/model/encyclopaedia'
import { pageText } from '@/services/tools/usePage'

const route = useRoute()
const router = useRouter()
const listing = useAsync(browseTerms)
const vocabularies = useAsync(fetchVocabularies)
const details = useAsync(fetchTermEntry)
const neighbours = useAsync(fetchNeighbours)
const graph = useAsync(fetchAnchorGraph)
/* Without the glossary, metadata keeps its vocabulary's order and no key has a description */
const glossary = useAsync(fetchGlossary)

const format = computed(() => String(route.params.format))
const glossaryKeys = computed(() => (glossary.data.value ?? []).filter(key => key.format === format.value))
const type = computed(() => termType(format.value))
const query = computed(() => queryValue(route.query, 'q'))
const vocabulary = computed(() => queryValue(route.query, 'vocabulary'))
const offset = computed(() => Math.max(0, Number(queryValue(route.query, 'offset')) || 0))
const sort = computed(() => queryValue(route.query, 'sort') || 'key')
const descending = computed(() => queryValue(route.query, 'order') === 'desc')
const sorts = computed(() => sortOptions(glossaryKeys.value))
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

watch([format, query, vocabulary, sort, descending, offset], () => {
  void listing.run({ format: format.value, vocabulary: vocabulary.value, query: query.value, sort: sort.value, descending: descending.value, offset: offset.value, limit: PAGE_SIZE })
}, { immediate: true })

watch([format, selected], () => {
  if (!selected.value) return
  void details.run(format.value, selected.value)
  void neighbours.run(format.value, selected.value)
  /* the graph of the anchor the term belongs to: none for a term no wombat term holds */
  void graph.run(format.value, selected.value)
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
          <select
            class="search-input"
            aria-label="Sort by"
            id="termSort"
            :value="sort"
            @change="navigate({ sort: ($event.target as HTMLSelectElement).value === 'key' ? null : ($event.target as HTMLSelectElement).value, offset: null })"
          >
            <option v-for="option in sorts" :key="option.value" :value="option.value">Sort by {{ option.label }}</option>
          </select>
          <button
            class="btn-reset"
            type="button"
            :aria-label="descending ? 'Descending, sort ascending' : 'Ascending, sort descending'"
            @click="navigate({ order: descending ? null : 'desc', offset: null })"
          >{{ descending ? '↓ Desc' : '↑ Asc' }}</button>
        </template>
        <table class="record-table">
          <thead><tr><th>Key</th><th>Vocabulary</th><th>Name</th></tr></thead>
          <tbody>
            <template v-if="listing.loading.value && !listing.data.value">
              <tr v-for="row in skeletonRows" :key="row">
                <td v-for="cell in 3" :key="cell"><SkeletonBlock :width="cell === 1 ? '160px' : '64px'" height="12px" /></td>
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
              <td><span class="vocabulary-tag" :class="{ 'wombat-mark': isWombat(entry.vocabulary) }">{{ entry.vocabulary }}</span></td>
              <td>{{ entry.name }}</td>
            </tr>
          </tbody>
        </table>
        <div v-if="listing.data.value && total === 0" class="table-empty">No term matches.</div>
        <div v-if="total > 0" class="list-pager">
          <span>{{ pageText(offset, shown.length, total) }}</span>
          <span class="list-pager-buttons">
            <button class="btn-reset" type="button" :disabled="offset === 0" @click="navigate({ offset: Math.max(0, offset - PAGE_SIZE) || null })">Previous</button>
            <button class="btn-reset" type="button" :disabled="offset + PAGE_SIZE >= total" @click="navigate({ offset: offset + PAGE_SIZE })">Next</button>
          </span>
        </div>
      </DataTable>

      <TermDetails
        v-if="selected"
        :entry="details.data.value"
        :neighbours="neighbours.data.value?.neighbours ?? []"
        :type-label="type.label"
        :module="selectedModule"
        :loading="details.loading.value"
        :error="details.error.value"
        :glossary="glossaryKeys"
        :graph="graph.data.value"
        @close="navigate({ term: null })"
      />
      <p v-else class="term-details term-details-empty page-desc">Select a key to see what its vocabulary says about it.</p>
    </div>
  </div>
</template>
