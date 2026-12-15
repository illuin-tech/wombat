<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { DESCRIPTION_MAX_LENGTH, descriptionError, ID_MAX_LENGTH, idError, NAME_MAX_LENGTH, nameError } from '@/domain/identifiers'
import type { WorkspaceInfo } from '@/domain/workspace'
import { errorText } from '@/services/api/client'
import { createWorkspace } from '@/services/api/workspaces'
import { useIdFromName } from '@/services/tools/useIdFromName'
import EmojiPicker from '@/components/EmojiPicker.vue'
import MarkdownEditor from '@/components/MarkdownEditor.vue'
import Modal from '@/components/Modal.vue'

/** Creates a workspace, its id derived from its name until edited. */
const props = defineProps<{ open: boolean }>()
const emit = defineEmits<{ close: []; created: [workspace: WorkspaceInfo] }>()

/** One emoji, with room for those made of several code points */
const ICON_MAX_LENGTH = 16

const name = ref('')
const description = ref('')
const icon = ref('')
const { id, idEdited, onIdInput, resetId } = useIdFromName(name, () => true)
const showErrors = ref(false)
const submitting = ref(false)
const error = ref<string | null>(null)
const idProblem = computed(() => idError(id.value))
const nameProblem = computed(() => nameError(name.value))
const descriptionProblem = computed(() => descriptionError(description.value))

watch(() => props.open, open => {
  if (!open) return
  resetId()
  name.value = ''
  description.value = ''
  icon.value = ''
  showErrors.value = false
  error.value = null
})

async function submit(): Promise<void> {
  showErrors.value = true
  if (idProblem.value || nameProblem.value || descriptionProblem.value) return
  submitting.value = true
  error.value = null
  try {
    emit('created', await createWorkspace({
      id: id.value,
      name: name.value.trim(),
      description: description.value.trim() || null,
      icon: icon.value.trim() || null,
    }))
  } catch (caught) {
    error.value = errorText(caught)
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <Modal :open="open" title="New workspace" @close="emit('close')">
    <form class="workspace-form" @submit.prevent="submit">
      <p class="page-desc">A workspace groups environments and simulations, and gives its members access to them.</p>
      <label class="form-field">
        <span class="filter-label">Name</span>
        <input v-model="name" type="text" :maxlength="NAME_MAX_LENGTH" />
        <span v-if="showErrors && nameProblem" class="form-error">{{ nameProblem }}</span>
      </label>
      <label class="form-field">
        <span class="filter-label">Id</span>
        <input :value="id" class="mono" type="text" :maxlength="ID_MAX_LENGTH" spellcheck="false" @input="onIdInput" />
        <span v-if="(showErrors || idEdited) && idProblem" class="form-error">{{ idProblem }}</span>
      </label>
      <div class="form-field">
        <span class="filter-label">Icon</span>
        <EmojiPicker v-model="icon" label="Icon" :maxlength="ICON_MAX_LENGTH" />
      </div>
      <div class="form-field">
        <MarkdownEditor
          v-model="description"
          label="Description"
          placeholder="What this workspace holds, and who it is for; Markdown is supported."
          :maxlength="DESCRIPTION_MAX_LENGTH"
        />
        <span v-if="showErrors && descriptionProblem" class="form-error">{{ descriptionProblem }}</span>
      </div>
      <span v-if="error" class="form-error" role="alert">{{ error }}</span>
      <div class="form-actions">
        <button class="btn-apply workspace-create" type="submit" :disabled="submitting">{{ submitting ? 'Creating…' : 'Create' }}</button>
        <button class="btn-reset" type="button" @click="emit('close')">Cancel</button>
      </div>
    </form>
  </Modal>
</template>
