<script setup lang="ts">
import { computed, onMounted, reactive, ref, shallowRef } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { DESCRIPTION_MAX_LENGTH, descriptionError, NAME_MAX_LENGTH, nameError } from '@/domain/identifiers'
import type { WorkspaceFields, WorkspaceInfo } from '@/domain/workspace'
import { errorText } from '@/services/api/client'
import { deleteWorkspace, fetchWorkspace, updateWorkspace } from '@/services/api/workspaces'
import { can } from '@/services/auth/permissions'
import { useAppInfo } from '@/services/auth/session'
import { useAutosave } from '@/services/tools/useAutosave'
import { autosaveStatusText, useAutosaveGuard } from '@/services/tools/useAutosaveGuard'
import { currentWorkspace, currentWorkspaceInfo, workspaceLocation } from '@/services/tools/workspace'
import ConfirmDeleteDialog from '@/components/ConfirmDeleteDialog.vue'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import EmojiPicker from '@/components/EmojiPicker.vue'
import MarkdownEditor from '@/components/MarkdownEditor.vue'
import NoticeCard from '@/components/NoticeCard.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import TimestampInfo from '@/components/TimestampInfo.vue'

/** A workspace's settings, for its admins: its name, icon and description, and its deletion by admins once empty. */
const route = useRoute()
const router = useRouter()
const { appInfo } = useAppInfo()
const workspace = shallowRef<WorkspaceInfo | null>(null)
const loading = ref(true)
const loadError = ref<string | null>(null)
const form = reactive({ name: '', icon: '', description: '' })
const confirmingDelete = ref(false)
const deleting = ref(false)
const deleteError = ref<string | null>(null)
/* Admins manage every workspace; a workspace's own admins edit it only */
const canManageAll = computed(() => can(appInfo.value?.user, 'ui.workspaces.manage'))
const empty = computed(() => workspace.value !== null && workspace.value.environmentCount === 0 && workspace.value.simulationCount === 0)
const nameProblem = computed(() => nameError(form.name))
const descriptionProblem = computed(() => descriptionError(form.description))

function fields(): WorkspaceFields {
  return { name: form.name.trim(), icon: form.icon.trim() || null, description: form.description.trim() || null }
}

const autosave = useAutosave(fields, async value => {
  workspace.value = await updateWorkspace(workspace.value!.id, value)
  currentWorkspaceInfo.value = workspace.value
}, { isValid: value => !nameError(value.name) && !descriptionError(value.description ?? '') })
const saveStatusText = computed(() => autosaveStatusText(autosave))
const guard = useAutosaveGuard(autosave)

async function load(): Promise<void> {
  loading.value = true
  loadError.value = null
  try {
    const loaded = await fetchWorkspace(route.params.workspace as string)
    workspace.value = loaded
    Object.assign(form, { name: loaded.name, icon: loaded.icon ?? '', description: loaded.description ?? '' })
    autosave.reset(fields())
  } catch (caught) {
    loadError.value = errorText(caught)
  } finally {
    loading.value = false
  }
}

async function remove(): Promise<void> {
  deleting.value = true
  deleteError.value = null
  try {
    await deleteWorkspace(workspace.value!.id)
    autosave.reset(fields())
    confirmingDelete.value = false
    /* The workspaces list is no workspace page: the header would keep showing the deleted one */
    currentWorkspace.value = null
    await router.push('/workspaces')
  } catch (caught) {
    deleteError.value = errorText(caught)
  } finally {
    deleting.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="main form-page">
    <RouterLink v-if="canManageAll" class="back-link" to="/workspaces">← Workspaces</RouterLink>

    <NoticeCard v-if="loadError" title="This workspace could not be loaded" tone="error">{{ loadError }}</NoticeCard>

    <div v-else-if="loading && !workspace" class="record-head record-head-loading">
      <SkeletonBlock width="240px" height="28px" />
      <SkeletonBlock width="360px" height="14px" />
    </div>

    <template v-else-if="workspace">
      <div class="record-head">
        <div class="record-head-main">
          <div class="workspace-head-title">
            <EmojiPicker v-model="form.icon" label="Icon" />
            <label class="record-title">
              <span class="visually-hidden">Name</span>
              <input v-model="form.name" class="record-name-input" type="text" :maxlength="NAME_MAX_LENGTH" placeholder="Name" />
            </label>
          </div>
          <span v-if="nameProblem" class="form-error">{{ nameProblem }}</span>

          <div class="record-id-line">
            <code class="record-id">{{ workspace.id }}</code>
          </div>

          <div class="record-description">
            <MarkdownEditor
              v-model="form.description"
              label="Description"
              placeholder="What this workspace holds, and who it is for; Markdown is supported."
              :maxlength="DESCRIPTION_MAX_LENGTH"
            />
            <span v-if="descriptionProblem" class="form-error">{{ descriptionProblem }}</span>
          </div>
        </div>

        <div class="record-head-side">
          <button
            v-if="canManageAll"
            class="btn-danger record-delete"
            type="button"
            :disabled="!empty"
            :title="empty ? undefined : 'Move its environments and simulations elsewhere first'"
            @click="confirmingDelete = true"
          >Delete</button>
        </div>

        <div class="record-head-foot">
          <span v-if="saveStatusText" class="save-status" :class="autosave.status.value" role="status">{{ saveStatusText }}</span>
          <TimestampInfo class="record-timestamps" :created-at="workspace.createdAt" :updated-at="workspace.updatedAt" />
        </div>
      </div>

      <nav class="kpi-row workspace-kpis" aria-label="What the workspace holds">
        <RouterLink class="kpi-card green workspace-kpi" :to="workspaceLocation('environments', {}, undefined, workspace.id)">
          <div class="kpi-label">Environments</div>
          <div class="kpi-value">{{ workspace.environmentCount }}</div>
        </RouterLink>
        <RouterLink class="kpi-card blue workspace-kpi" :to="workspaceLocation('simulations', {}, undefined, workspace.id)">
          <div class="kpi-label">Simulations</div>
          <div class="kpi-value">{{ workspace.simulationCount }}</div>
        </RouterLink>
      </nav>
    </template>

    <ConfirmDeleteDialog
      v-if="workspace"
      :open="confirmingDelete"
      :title="`Delete ${workspace.name}`"
      :expected="workspace.id"
      :busy="deleting"
      :error="deleteError"
      @close="confirmingDelete = false"
      @confirm="remove"
    >
      The workspace is deleted for good, and its members lose their role in it.
    </ConfirmDeleteDialog>

    <ConfirmDialog v-if="guard.leaving.value" open title="Leave without saving?" confirm-label="Leave" @close="guard.stay()" @confirm="guard.leave()">
      Some changes could not be saved.
    </ConfirmDialog>
  </div>
</template>
