<script setup lang="ts">
import { computed, ref } from 'vue'
import { isWombat, type Equivalent, type GlossaryKey, type TermEntry } from '@/domain/term'
import type { AnchorGraph as Graph } from '@/domain/termReconciliation'
import { equivalentGroups, metadataEntries, metadataText, termLocation } from '@/pages/encyclopaedia/model/encyclopaedia'
import { errorText } from '@/services/api/client'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import PillHint from '@/components/PillHint.vue'
import Modal from '@/components/Modal.vue'
import AnchorGraph from '@/pages/encyclopaedia/components/AnchorGraph.vue'
import AnchorGraphPreview from '@/pages/encyclopaedia/components/AnchorGraphPreview.vue'

const props = defineProps<{
  entry: TermEntry | null
  equivalents?: readonly Equivalent[]
  typeLabel: string
  module: string | null
  loading: boolean
  error: unknown
  glossary?: readonly GlossaryKey[]
  /** The graph of a wombat term's anchor, null for any other term. */
  graph?: Graph | null
}>()
const emit = defineEmits<{ close: [] }>()
const metadata = computed(() => metadataEntries(props.entry?.metadata ?? {}, props.glossary))
const groups = computed(() => equivalentGroups(props.equivalents ?? []))
const showingGraph = ref(false)
</script>

<template>
  <aside class="term-details" aria-label="Term details">
    <div class="term-details-head">
      <div class="term-details-title">
        <span class="filter-label">{{ typeLabel }}</span>
        <span v-if="entry" class="term-details-key-line">
          <code class="term-details-key">{{ entry.key }}</code>
          <PillHint v-if="isWombat(entry.vocabulary)" hint="A wombat term: Wombat created it from the vocabularies that list this model, and matches their terms to it." :width="320">
            <span class="wombat-verified" aria-label="Wombat term">★</span>
          </PillHint>
        </span>
        <span v-if="entry?.name">{{ entry.name }}</span>
      </div>
      <button class="btn-reset" type="button" @click="emit('close')">Close</button>
    </div>
    <div v-if="error" class="form-error" role="alert">{{ errorText(error) }}</div>
    <SkeletonBlock v-else-if="loading && !entry" width="60%" height="14px" />
    <template v-else-if="entry">
      <dl class="encyclopaedia-facts">
        <dt>Term</dt><dd><code class="tech-name" :class="{ 'wombat-mark': isWombat(entry.term) }">{{ entry.term }}</code></dd>
        <dt>Vocabulary</dt><dd><span class="vocabulary-tag" :class="{ 'wombat-mark': isWombat(entry.vocabulary) }">{{ entry.vocabulary }}</span></dd>
        <template v-if="module"><dt>Module</dt><dd><code class="tech-name">{{ module }}</code></dd></template>
        <template v-if="entry.head && entry.vocabulary !== 'wombat'">
          <dt>Wombat term</dt>
          <dd><RouterLink :to="termLocation(entry.format, entry.head)"><code class="tech-name" :class="{ 'wombat-mark': isWombat(entry.head) }">{{ entry.head }}</code></RouterLink></dd>
        </template>
      </dl>
      <div v-if="graph" class="term-details-metadata">
        <span class="filter-label">Graph</span>
        <p class="page-desc">{{ graph.nodes.length - 1 }} term(s) linked around <code class="tech-name" :class="{ 'wombat-mark': isWombat(graph.root) }">{{ graph.root }}</code>, its variant anchors included.</p>
        <AnchorGraphPreview :graph="graph" :current="entry.term" @open="showingGraph = true" />
        <Modal :open="showingGraph" :title="`Links of ${graph.root}`" @close="showingGraph = false">
          <AnchorGraph :graph="graph" :format="entry.format" :current="entry.term" />
        </Modal>
      </div>
      <div v-for="group in groups" :key="group.label" class="term-details-metadata">
        <span class="filter-label">{{ group.label }}</span>
        <ul class="term-equivalents">
          <li v-for="equivalent in group.equivalents" :key="equivalent.entry.term">
            <RouterLink :to="termLocation(equivalent.entry.format, equivalent.entry.term)"><code class="tech-name" :class="{ 'wombat-mark': isWombat(equivalent.entry.term) }">{{ equivalent.entry.term }}</code></RouterLink>
            <span v-if="equivalent.relation" class="vocabulary-tag">{{ equivalent.relation }}</span>
          </li>
        </ul>
      </div>
      <div class="term-details-metadata">
        <span class="filter-label">Metadata</span>
        <dl v-if="metadata.length > 0" class="encyclopaedia-facts">
          <template v-for="{ key, value, description } in metadata" :key="key">
            <dt>
              <PillHint v-if="description" :hint="description">
                <span class="glossary-key">
                  <svg class="glossary-star" width="11" height="11" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M12 2l3.09 6.26L22 9.27l-5 4.87 1.18 6.88L12 17.77l-6.18 3.25L7 14.14 2 9.27l6.91-1.01L12 2z" /></svg>
                  <code>{{ key }}</code>
                </span>
              </PillHint>
              <code v-else>{{ key }}</code>
            </dt>
            <dd class="term-details-value">
              <RouterLink v-if="value.type === 'term'" :to="termLocation(value.format, value.term)">
                <code class="tech-name" :class="{ 'wombat-mark': isWombat(value.term) }">{{ value.term }}</code>
              </RouterLink>
              <template v-else-if="value.type === 'items'">
                <span v-for="(item, index) in value.items" :key="index" class="term-details-item">
                  <RouterLink v-if="item.type === 'term'" :to="termLocation(item.format, item.term)">
                    <code class="tech-name" :class="{ 'wombat-mark': isWombat(item.term) }">{{ item.term }}</code>
                  </RouterLink>
                  <template v-else>{{ metadataText(item) }}</template>
                </span>
              </template>
              <template v-else>{{ metadataText(value) }}</template>
            </dd>
          </template>
        </dl>
        <p v-else class="page-desc">No details from this vocabulary.</p>
      </div>
    </template>
  </aside>
</template>
