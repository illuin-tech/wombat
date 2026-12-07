<script setup lang="ts">
import { computed } from 'vue'
import type { VocabularyState } from '@/domain/term'
import { can } from '@/services/auth/permissions'
import { useAppInfo } from '@/services/auth/session'
import { asUserDate } from '@/services/format/formatters'
import Modal from '@/components/Modal.vue'
import { vocabularyTypes } from '@/pages/encyclopaedia/model/encyclopaedia'

const props = defineProps<{ state: VocabularyState | null }>()
const emit = defineEmits<{ close: [] }>()

const { appInfo } = useAppInfo()
const canReadModules = computed(() => can(appInfo.value?.user, 'ui.modules.read'))
const types = computed(() => (props.state ? vocabularyTypes(props.state) : []))
</script>

<template>
  <Modal :open="state !== null" :title="state ? `Vocabulary ${state.vocabulary}` : ''" @close="emit('close')">
    <div v-if="state" class="vocabulary-dialog">
      <dl class="encyclopaedia-facts">
        <dt>Module</dt>
        <dd v-if="!state.module">None: the reconciliation generates it from the other vocabularies</dd>
        <dd v-else class="vocabulary-module">
          <code class="tech-name">{{ state.module }}</code>
          <RouterLink v-if="canReadModules" class="asset-type-link" :to="{ name: 'module', params: { type: state.module } }" title="See the module" aria-label="See the module">
            <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
              <circle cx="11" cy="11" r="7" />
              <path d="m21 21-4.35-4.35" />
            </svg>
          </RouterLink>
        </dd>
        <dt>Terms</dt>
        <dd>{{ state.total === 0 ? 'None listed' : state.total.toLocaleString('en-US') }}</dd>
        <dt>Refreshed</dt>
        <dd>{{ state.refreshedAt ? asUserDate(state.refreshedAt) : 'Not listed yet' }}</dd>
        <template v-if="state.failedAt">
          <dt>Last refresh</dt>
          <dd class="form-error">Failed {{ asUserDate(state.failedAt) }}, keeping the terms listed before: {{ state.error }}</dd>
        </template>
      </dl>
      <div v-if="types.length > 0" class="vocabulary-types">
        <span class="filter-label">Browse its terms</span>
        <RouterLink
          v-for="type in types"
          :key="type.format"
          class="vocabulary-type-link"
          :to="{ name: 'encyclopaedia-type', params: { format: type.format }, query: { vocabulary: state.vocabulary } }"
        >
          <span>{{ type.label }}</span>
          <span class="vocabulary-type-count">{{ type.count.toLocaleString('en-US') }} ›</span>
        </RouterLink>
      </div>
      <p v-else-if="state.refreshedAt" class="page-desc">This module declares its vocabulary without listing its terms.</p>
    </div>
  </Modal>
</template>
