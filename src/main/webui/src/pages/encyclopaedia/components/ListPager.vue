<script setup lang="ts">
import { pageText } from '@/pages/encyclopaedia/model/encyclopaedia'

/** Previous and Next over a list served a page at a time, with where the page sits in it. */
defineProps<{ offset: number; shown: number; total: number; size: number }>()
const emit = defineEmits<{ page: [offset: number] }>()
</script>

<template>
  <div v-if="total > 0" class="encyclopaedia-pager">
    <span>{{ pageText(offset, shown, total) }}</span>
    <span class="encyclopaedia-pager-buttons">
      <button class="btn-reset" type="button" :disabled="offset === 0" @click="emit('page', Math.max(0, offset - size))">Previous</button>
      <button class="btn-reset" type="button" :disabled="offset + size >= total" @click="emit('page', offset + size)">Next</button>
    </span>
  </div>
</template>
