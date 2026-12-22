<script setup lang="ts">
import { inject } from 'vue'
import { IN_PILL_HINT } from '@/components/PillHint.vue'

/** The worker declaring an asset, by its id. */
defineProps<{ worker: string }>()
const inHint = inject(IN_PILL_HINT, false)
</script>

<template>
  <span class="status-chip worker-chip" :title="inHint ? undefined : `Declared by worker ${worker}`">
    <svg width="11" height="11" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="2" y="2" width="20" height="8" rx="2" /><rect x="2" y="14" width="20" height="8" rx="2" /><path d="M6 6h.01M6 18h.01" /></svg>
    <span class="visually-hidden">Worker</span>
    {{ worker }}
  </span>
</template>
