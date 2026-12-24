<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { secretKeyError } from '@/domain/secret'
import { errorText } from '@/services/api/client'
import { createSecret, replaceSecret } from '@/services/api/secrets'
import Modal from '@/components/Modal.vue'

/** Adds a secret, or replaces the value of the one named `replaced`. */
const props = defineProps<{ open: boolean; replaced: string | null }>()
const emit = defineEmits<{ close: []; saved: [] }>()

const key = ref('')
const value = ref('')
const showErrors = ref(false)
const submitting = ref(false)
const error = ref<string | null>(null)
/* An existing secret may have a name the forms don't accept, e.g. a nested Vault one */
const keyProblem = computed(() => props.replaced === null ? secretKeyError(key.value) : null)
const valueProblem = computed(() => value.value.trim() ? null : 'A value is required.')

/* On closing too: the value must not stay in the page */
watch(() => props.open, () => {
  key.value = props.replaced ?? ''
  value.value = ''
  showErrors.value = false
  error.value = null
})

async function submit(): Promise<void> {
  showErrors.value = true
  if (keyProblem.value || valueProblem.value || submitting.value) return
  submitting.value = true
  error.value = null
  /* A token pasted with its line break makes an invalid HTTP header */
  const saved = value.value.replace(/[\r\n]+$/, '')
  try {
    await (props.replaced === null ? createSecret(key.value, saved) : replaceSecret(props.replaced, saved))
    emit('saved')
  } catch (caught) {
    error.value = errorText(caught)
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <Modal :open="open" :title="replaced === null ? 'Add a secret' : 'Replace a secret'" @close="emit('close')">
    <form class="modal-form secret-form" @submit.prevent="submit">
      <label class="form-field">
        <span class="filter-label">Name</span>
        <input v-model="key" class="mono" type="text" autocomplete="off" spellcheck="false" placeholder="SECRET_NAME" :disabled="replaced !== null" />
        <span v-if="(showErrors || key) && keyProblem" class="form-error">{{ keyProblem }}</span>
        <span v-else-if="replaced === null" class="form-hint">Assets refer to the secret by this name.</span>
      </label>
      <label class="form-field">
        <span class="filter-label">{{ replaced === null ? 'Value' : 'New value' }}</span>
        <!-- No spellcheck: some browsers send what they check to a server -->
        <textarea v-model="value" class="mono" rows="6" autocomplete="off" autocapitalize="off" spellcheck="false" />
        <span v-if="showErrors && valueProblem" class="form-error">{{ valueProblem }}</span>
        <span v-else class="form-hint">
          It can span several lines, e.g. a kubeconfig, and is never shown again once saved.
          <template v-if="replaced !== null">Wombat cannot bring the current value back.</template>
        </span>
      </label>
      <span v-if="error" class="form-error" role="alert">{{ error }}</span>
      <div class="form-actions">
        <button class="btn-apply secret-save" type="submit" :disabled="submitting">{{ submitting ? 'Saving…' : replaced === null ? 'Add' : 'Replace' }}</button>
        <button class="btn-reset" type="button" @click="emit('close')">Cancel</button>
      </div>
    </form>
  </Modal>
</template>
