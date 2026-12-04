<script setup lang="ts">
import { computed } from 'vue'
import type { GlossaryKey, MetadataValue } from '@/domain/term'
import { metadataTags } from '@/pages/encyclopaedia/model/encyclopaedia'
import PillHint from '@/components/PillHint.vue'

const props = defineProps<{ metadata: Readonly<Record<string, MetadataValue>>; glossary?: readonly GlossaryKey[] }>()
const shown = computed(() => metadataTags(props.metadata, props.glossary))
</script>

<template>
  <span class="metadata-tags">
    <template v-for="tag in shown.tags" :key="tag.title">
      <PillHint v-if="tag.description">
        <span class="metadata-tag glossary-key">{{ tag.text }}</span>
        <template #hint><code class="glossary-hint-title">{{ tag.title }}</code>{{ tag.description }}</template>
      </PillHint>
      <span v-else class="metadata-tag" :title="tag.title">{{ tag.text }}</span>
    </template>
    <span v-if="shown.more > 0" class="metadata-more">+{{ shown.more }}</span>
  </span>
</template>
