<script setup lang="ts">
import { computed, onMounted, reactive, ref, shallowRef } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { DESCRIPTION_MAX_LENGTH, descriptionError, NAME_MAX_LENGTH, nameError } from '@/domain/identifiers'
import type { WorkspaceFields, WorkspaceInfo, WorkspaceMember, WorkspaceRole } from '@/domain/workspace'
import { errorText } from '@/services/api/client'
import {
  deleteWorkspace,
  fetchMembers,
  fetchWorkspace,
  grantMember,
  mergeWorkspace,
  moveWorkspace,
  removeMember,
  updateWorkspace,
} from '@/services/api/workspaces'
import { can } from '@/services/auth/permissions'
import { useAppInfo } from '@/services/auth/session'
import { asUserDate } from '@/services/format/formatters'
import { useAutosave } from '@/services/tools/useAutosave'
import { autosaveStatusText, useAutosaveGuard } from '@/services/tools/useAutosaveGuard'
import { currentWorkspace, currentWorkspaceInfo, workspaceLocation } from '@/services/tools/workspace'
import ConfirmDeleteDialog from '@/components/ConfirmDeleteDialog.vue'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import DataTable from '@/components/DataTable.vue'
import EmojiPicker from '@/components/EmojiPicker.vue'
import MarkdownEditor from '@/components/MarkdownEditor.vue'
import MoveDialog from '@/components/MoveDialog.vue'
import NoticeCard from '@/components/NoticeCard.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import TimestampInfo from '@/components/TimestampInfo.vue'
import AddMemberDialog from '@/pages/workspaces/components/AddMemberDialog.vue'

/** A workspace's settings, for its admins: its name, icon and description, its members, and moving what it holds elsewhere. */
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
const members = ref<WorkspaceMember[] | null>(null)
const membersError = ref<string | null>(null)
const addingMember = ref(false)
const removingMember = ref<WorkspaceMember | null>(null)
const operation = ref<'move' | 'merge' | null>(null)
const operating = ref(false)
const operationError = ref<string | null>(null)
/* Admins manage every workspace and its members; a workspace's own admins edit it, and see who is in */
const canManageAll = computed(() => can(appInfo.value?.user, 'ui.workspaces.manage'))
const canManageMembers = computed(() => can(appInfo.value?.user, 'api.workspace.manage'))
/* Members are users who signed in: there are none without authentication */
const showMembers = computed(() => appInfo.value?.auth.enabled ?? false)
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

function count(value: number, noun: string): string {
  return `${value} ${noun}${value === 1 ? '' : 's'}`
}

function roleLabel(role: WorkspaceRole): string {
  return role === 'admin' ? 'Admin' : 'User'
}

async function load(): Promise<void> {
  loading.value = true
  loadError.value = null
  try {
    const loaded = await fetchWorkspace(route.params.workspace as string)
    workspace.value = loaded
    Object.assign(form, { name: loaded.name, icon: loaded.icon ?? '', description: loaded.description ?? '' })
    autosave.reset(fields())
    await loadMembers()
  } catch (caught) {
    loadError.value = errorText(caught)
  } finally {
    loading.value = false
  }
}

async function loadMembers(): Promise<void> {
  if (!showMembers.value) return
  try {
    members.value = await fetchMembers(workspace.value!.id)
  } catch (caught) {
    membersError.value = errorText(caught)
  }
}

async function changeMembers(change: () => Promise<void>): Promise<void> {
  membersError.value = null
  try {
    await change()
  } catch (caught) {
    membersError.value = errorText(caught)
  }
  await loadMembers()
}

function changeRole(member: WorkspaceMember, role: WorkspaceRole): Promise<void> {
  return changeMembers(() => grantMember(workspace.value!.id, member.userId, role))
}

async function confirmRemoveMember(): Promise<void> {
  const member = removingMember.value!
  removingMember.value = null
  await changeMembers(() => removeMember(workspace.value!.id, member.userId))
}

function memberAdded(): Promise<void> {
  addingMember.value = false
  return loadMembers()
}

/* A merge deletes this workspace, so the page goes to the one merged into; a move leaves it empty here */
async function operate(to: string | null): Promise<void> {
  operating.value = true
  operationError.value = null
  try {
    const id = workspace.value!.id
    if (operation.value === 'merge') {
      await mergeWorkspace(id, to)
      autosave.reset(fields())
      operation.value = null
      await router.push(to === null ? workspaceLocation('home', {}, undefined, null) : { name: 'workspace-settings', params: { workspace: to } })
    } else {
      await moveWorkspace(id, to)
      operation.value = null
      workspace.value = await fetchWorkspace(id)
    }
  } catch (caught) {
    operationError.value = errorText(caught)
  } finally {
    operating.value = false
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
          <button v-if="!empty" class="btn-reset workspace-move" type="button" @click="operation = 'move'">Move everything to…</button>
          <button v-if="canManageMembers" class="btn-reset workspace-merge" type="button" @click="operation = 'merge'">Merge into…</button>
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

      <DataTable v-if="showMembers" title="Members">
        <template v-if="canManageMembers" #controls>
          <button class="btn-apply member-add-open" type="button" @click="addingMember = true">Add member</button>
        </template>
        <p class="table-note">
          Users read this workspace's environments, simulations and impact. Admins also edit them and the workspace's settings,
          and can use every stored secret. Instance admins reach every workspace without being listed.
        </p>
        <div v-if="membersError" class="form-error table-note" role="alert">{{ membersError }}</div>
        <table v-if="members && members.length > 0" class="record-table">
          <thead><tr><th>Name</th><th>Role</th><th>Member since</th><th></th></tr></thead>
          <tbody>
            <tr v-for="member in members" :key="member.userId" class="workspace-member">
              <td class="name">
                {{ member.name }}
                <span v-if="member.email" class="record-id">{{ member.email }}</span>
              </td>
              <td>
                <select
                  v-if="canManageMembers"
                  class="member-role"
                  :value="member.role"
                  :aria-label="`Role of ${member.name}`"
                  @change="changeRole(member, ($event.target as HTMLSelectElement).value as WorkspaceRole)"
                >
                  <option value="user">User</option>
                  <option value="admin">Admin</option>
                </select>
                <template v-else>{{ roleLabel(member.role) }}</template>
              </td>
              <td>{{ asUserDate(member.grantedAt) }}</td>
              <td class="record-row-actions">
                <button v-if="canManageMembers" class="btn-link-inline member-remove" type="button" @click="removingMember = member">Remove</button>
              </td>
            </tr>
          </tbody>
        </table>
        <div v-else-if="members" class="table-empty">No members yet: only instance admins reach this workspace.</div>
      </DataTable>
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

    <MoveDialog
      v-if="workspace"
      :open="operation !== null"
      :title="operation === 'merge' ? `Merge ${workspace.name}` : `Move everything out of ${workspace.name}`"
      :from="workspace.id"
      :permissions="['api.environment.write', 'api.simulation.write']"
      :action="operation === 'merge' ? 'Merge' : 'Move everything'"
      :busy-action="operation === 'merge' ? 'Merging…' : 'Moving…'"
      :expected="workspace.id"
      :busy="operating"
      :error="operationError"
      @close="operation = null"
      @confirm="operate"
    >
      <template #default="{ target, to }">
        <p>
          Its {{ count(workspace.environmentCount, 'environment') }} and {{ count(workspace.simulationCount, 'simulation') }}
          move to {{ to === undefined ? 'the workspace picked' : target }}, with their assets, and keep their ids.
          <template v-if="operation === 'merge'">Then {{ workspace.name }} is deleted.</template>
          <template v-else>{{ workspace.name }} and its members stay.</template>
        </p>
        <template v-if="operation === 'merge' && members && members.length > 0">
          <p v-if="to === null">Its members lose their role here: the default workspace has no members.</p>
          <template v-else>
            <p>Its members join {{ to === undefined ? 'the workspace picked' : target }}, keeping the higher role of those already there:</p>
            <ul class="workspace-merged-members">
              <li v-for="member in members" :key="member.userId">{{ member.name }}, {{ roleLabel(member.role).toLowerCase() }}</li>
            </ul>
          </template>
        </template>
      </template>
    </MoveDialog>

    <AddMemberDialog
      v-if="workspace"
      :open="addingMember"
      :workspace="workspace.id"
      :members="(members ?? []).map(member => member.userId)"
      @close="addingMember = false"
      @added="memberAdded"
    />

    <ConfirmDialog
      v-if="removingMember"
      open
      :title="`Remove ${removingMember.name}`"
      confirm-label="Remove"
      @close="removingMember = null"
      @confirm="confirmRemoveMember"
    >
      They lose their role in this workspace. Their roles on the instance stay.
    </ConfirmDialog>

    <ConfirmDialog v-if="guard.leaving.value" open title="Leave without saving?" confirm-label="Leave" @close="guard.stay()" @confirm="guard.leave()">
      Some changes could not be saved.
    </ConfirmDialog>
  </div>
</template>
