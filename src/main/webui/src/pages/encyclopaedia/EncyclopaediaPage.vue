<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import type { TermEntry } from '@/domain/term'
import { errorText } from '@/services/api/client'
import { browseTerms, fetchVocabularies } from '@/services/api/terms'
import { asUserDate } from '@/services/format/formatters'
import { useAsync } from '@/services/tools/useAsync'
import DataTable from '@/components/DataTable.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import PageHead from '@/layout/PageHead.vue'
import VocabularyDialog from '@/pages/encyclopaedia/components/VocabularyDialog.vue'
import { queryValue, termType, typeCards } from '@/pages/encyclopaedia/model/encyclopaedia'

const route = useRoute()
const router = useRouter()
const vocabularies = useAsync(fetchVocabularies)
const results = useAsync(browseTerms)
const search = ref('')
const cards = computed(() => typeCards(vocabularies.data.value ?? []))
const searching = computed(() => search.value.trim().length > 0)
/* `?vocabulary=` opens its modal, which the module page links to */
const opened = computed(() => {
  const vocabulary = queryValue(route.query, 'vocabulary')
  return vocabularies.data.value?.find(state => state.vocabulary === vocabulary) ?? null
})
const SEARCH_LIMIT = 25
let searchTimer: ReturnType<typeof setTimeout> | undefined

watch(search, (query) => {
  clearTimeout(searchTimer)
  if (query.trim()) searchTimer = setTimeout(() => void results.run({ query: query.trim(), limit: SEARCH_LIMIT }), 200)
})

function openEntry(entry: TermEntry): void {
  void router.push({ name: 'encyclopaedia-type', params: { format: entry.format }, query: { q: entry.key, term: entry.term } })
}

function openVocabulary(vocabulary: string): void {
  void router.replace({ query: { ...route.query, vocabulary } })
}

function closeVocabulary(): void {
  const { vocabulary: _, ...query } = route.query
  void router.replace({ query })
}

onMounted(() => vocabularies.run())
onBeforeUnmount(() => clearTimeout(searchTimer))
</script>

<template>
  <div class="main">
    <div class="list-head">
      <PageHead title="Encyclopaedia" description="What Wombat knows about the things it models, in one place. It gathers reference data from registered modules, each under its own vocabulary, and covers models, model providers, cloud providers and cloud instance types." />
      <label class="encyclopaedia-search">
        <span class="filter-label">Search all terms</span>
        <input v-model="search" type="search" class="search-input" placeholder="claude, qwen3, m5.large…" id="encyclopaediaSearch" />
      </label>
    </div>

    <div v-if="vocabularies.error.value" class="form-error" role="alert">{{ errorText(vocabularies.error.value) }}</div>

    <DataTable v-if="searching" title="Matching terms">
      <div v-if="results.error.value" class="form-error" role="alert">{{ errorText(results.error.value) }}</div>
      <table class="record-table">
        <thead><tr><th>Key</th><th>Vocabulary</th><th>Type</th><th>Name</th></tr></thead>
        <tbody>
          <tr
            v-for="entry in results.data.value?.entries ?? []"
            :key="`${entry.format}/${entry.term}`"
            class="record-row"
            tabindex="0"
            @click="openEntry(entry)"
            @keydown.enter="openEntry(entry)"
          >
            <td><span class="term-key">{{ entry.key }}</span></td>
            <td><span class="vocabulary-tag">{{ entry.vocabulary }}</span></td>
            <td>{{ termType(entry.format)?.label }}</td>
            <td>{{ entry.name }}</td>
          </tr>
        </tbody>
      </table>
      <div v-if="results.data.value" class="table-empty">
        {{ results.data.value.total === 0 ? 'No term matches.' : results.data.value.total > SEARCH_LIMIT ? `${results.data.value.total.toLocaleString('en-US')} terms match, the first ${SEARCH_LIMIT} above.` : '' }}
      </div>
    </DataTable>

    <template v-else>
      <div class="encyclopaedia-cards">
        <RouterLink v-for="card in cards" :key="card.format" class="encyclopaedia-card" :to="{ name: 'encyclopaedia-type', params: { format: card.format } }">
          <span class="encyclopaedia-card-label">{{ card.label }}</span>
          <SkeletonBlock v-if="vocabularies.loading.value && !vocabularies.data.value" width="80px" height="28px" />
          <span v-else class="encyclopaedia-card-total">{{ card.total.toLocaleString('en-US') }}</span>
          <span class="encyclopaedia-card-vocabularies">
            <span v-for="counted in card.vocabularies" :key="counted.vocabulary" class="vocabulary-count">
              <span class="vocabulary-tag">{{ counted.vocabulary }}</span>
              <span class="vocabulary-count-value">{{ counted.count.toLocaleString('en-US') }}</span>
            </span>
            <span
              v-if="card.more.length > 0"
              class="vocabulary-count vocabulary-count-value"
              :title="card.more.map(counted => `${counted.vocabulary}: ${counted.count.toLocaleString('en-US')}`).join('\n')"
            >+{{ card.more.length }}</span>
          </span>
        </RouterLink>
      </div>

      <DataTable title="Vocabularies">
        <table class="record-table">
          <thead><tr><th>Vocabulary</th><th>Module</th><th>Terms</th><th>Refreshed</th></tr></thead>
          <tbody>
            <tr
              v-for="state in vocabularies.data.value ?? []"
              :key="state.vocabulary"
              class="record-row"
              tabindex="0"
              @click="openVocabulary(state.vocabulary)"
              @keydown.enter="openVocabulary(state.vocabulary)"
            >
              <td><span class="vocabulary-tag">{{ state.vocabulary }}</span></td>
              <td><code class="tech-name">{{ state.module }}</code></td>
              <td>{{ state.total === 0 ? 'None listed' : state.total.toLocaleString('en-US') }}</td>
              <td>
                <span v-if="state.failedAt" class="form-error">Last refresh failed</span>
                <span v-else>{{ state.refreshedAt ? asUserDate(state.refreshedAt) : 'Not listed yet' }}</span>
              </td>
            </tr>
          </tbody>
        </table>
      </DataTable>
    </template>

    <VocabularyDialog :state="opened" @close="closeVocabulary" />
  </div>
</template>
