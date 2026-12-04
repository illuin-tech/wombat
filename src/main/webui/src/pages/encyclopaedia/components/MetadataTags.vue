<script setup lang="ts">
import { computed } from 'vue'
import type { GlossaryKey, MetadataValue } from '@/domain/term'
import { metadataTags } from '@/pages/encyclopaedia/model/encyclopaedia'

const props = defineProps<{ metadata: Readonly<Record<string, MetadataValue>>; glossary?: readonly GlossaryKey[] }>()
const shown = computed(() => metadataTags(props.metadata, props.glossary))
</script>

<template>
  <span class="metadata-tags">
    <span v-for="tag in shown.tags" :key="tag.title" class="metadata-tag" :title="tag.title">{{ tag.text }}</span>
    <span v-if="shown.more > 0" class="metadata-more">+{{ shown.more }}</span>
  </span>
</template>
