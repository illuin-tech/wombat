<script setup lang="ts">
import { computed } from 'vue'
import type { GlossaryKey, TermEntry } from '@/domain/term'
import { metadataEntries, metadataText, termLocation } from '@/pages/encyclopaedia/model/encyclopaedia'
import { errorText } from '@/services/api/client'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import PillHint from '@/components/PillHint.vue'

const props = defineProps<{ entry: TermEntry | null; typeLabel: string; module: string | null; loading: boolean; error: unknown; glossary?: readonly GlossaryKey[] }>()
const emit = defineEmits<{ close: [] }>()
const metadata = computed(() => metadataEntries(props.entry?.metadata ?? {}, props.glossary))
</script>

<template>
  <aside class="term-details" aria-label="Term details">
    <div class="term-details-head">
      <div class="term-details-title">
        <span class="filter-label">{{ typeLabel }}</span>
        <code v-if="entry" class="term-details-key">{{ entry.key }}</code>
        <span v-if="entry?.name">{{ entry.name }}</span>
      </div>
      <button class="btn-reset" type="button" @click="emit('close')">Close</button>
    </div>
    <div v-if="error" class="form-error" role="alert">{{ errorText(error) }}</div>
    <SkeletonBlock v-else-if="loading && !entry" width="60%" height="14px" />
    <template v-else-if="entry">
      <dl class="encyclopaedia-facts">
        <dt>Term</dt><dd><code class="tech-name">{{ entry.term }}</code></dd>
        <dt>Vocabulary</dt><dd><span class="vocabulary-tag">{{ entry.vocabulary }}</span></dd>
        <template v-if="module"><dt>Module</dt><dd><code class="tech-name">{{ module }}</code></dd></template>
      </dl>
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
                <code class="tech-name">{{ value.term }}</code>
              </RouterLink>
              <template v-else-if="value.type === 'items'">
                <span v-for="(item, index) in value.items" :key="index" class="term-details-item">
                  <RouterLink v-if="item.type === 'term'" :to="termLocation(item.format, item.term)">
                    <code class="tech-name">{{ item.term }}</code>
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
