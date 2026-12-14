<script setup lang="ts">
import type { PlacedBy } from '@/domain/termReconciliation'

defineProps<{ placedBy: readonly PlacedBy[] }>()
</script>

<template>
  <span class="rule-reasons">
    <span v-for="(by, index) in placedBy" :key="index" class="rule-reason">
      <span v-if="index > 0" class="page-desc">then</span>
      <code class="tech-name">{{ by.rule }}</code>
      <span v-if="by.why">{{ by.why }}</span>
    </span>
  </span>
</template>
