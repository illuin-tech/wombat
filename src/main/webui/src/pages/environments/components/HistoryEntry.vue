<script setup lang="ts">
import { ref, useId } from 'vue'
import type { AssetFieldChange } from '@/services/api/environments'
import { fieldText } from '@/pages/environments/model/assetHistory'

/**
 * A change of an asset's history, folded to its summary: opened, it shows the asset it left, and next to it what changed
 * from the change before it.
 *
 * @param changes   what changed from the change before, `null` for the first one recorded
 * @param noun      what an entry is, e.g. `change` or `profile`
 * @param firstText what to say when there is nothing to compare it with
 * @param expanded  whether it starts opened
 */
const props = withDefaults(defineProps<{
  summary: string
  value: unknown
  changes: AssetFieldChange[] | null
  noun?: string
  firstText?: string
  expanded?: boolean
}>(), {
  noun: 'change',
  firstText: 'The first one recorded.',
  expanded: false,
})

const open = ref(props.expanded)
const regionId = useId()
</script>

<template>
  <div class="history-entry" :class="{ open }">
    <button class="history-entry-toggle" type="button" :aria-expanded="open" :aria-controls="regionId" @click="open = !open">
      <svg class="history-entry-chevron" width="10" height="10" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m9 18 6-6-6-6" /></svg>
      <span class="history-entry-summary">{{ summary }}</span>
    </button>
    <Transition name="history-entry-expand">
      <div v-if="open" :id="regionId" class="history-entry-region">
        <div class="history-entry-content">
          <pre class="asset-history-json history-entry-value">{{ JSON.stringify(value, null, 2) }}</pre>
          <div class="history-entry-transition">
            <span class="filter-label">From the {{ noun }} before</span>
            <p v-if="changes === null" class="form-hint">{{ firstText }}</p>
            <p v-else-if="changes.length === 0" class="form-hint">Nothing changed.</p>
            <ul v-else class="history-entry-changes" :aria-label="`Changed from the ${noun} before`">
              <li v-for="change in changes" :key="change.path">
                <code class="history-entry-path">{{ change.path }}</code>
                <span class="history-entry-before">{{ fieldText(change.before) }}</span>
                <span aria-hidden="true">→</span>
                <span class="visually-hidden">became</span>
                <span class="history-entry-after">{{ fieldText(change.after) }}</span>
              </li>
            </ul>
          </div>
        </div>
      </div>
    </Transition>
  </div>
</template>
