<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { UserInfo } from '@/domain/access'
import type { WorkspaceRole } from '@/domain/workspace'
import { errorText } from '@/services/api/client'
import { fetchUserPage } from '@/services/api/users'
import { grantMember } from '@/services/api/workspaces'
import Modal from '@/components/Modal.vue'

/** Grants a role in the workspace to someone who signed in to Wombat and is not a member yet. */
const props = defineProps<{ open: boolean; workspace: string; members: string[] }>()
const emit = defineEmits<{ close: []; added: [] }>()

const SHOWN = 10
const SEARCH_DELAY_MS = 200

const search = ref('')
const users = ref<UserInfo[]>([])
const userId = ref<string | null>(null)
const role = ref<WorkspaceRole>('user')
const busy = ref(false)
const error = ref<string | null>(null)
const candidates = computed(() => users.value.filter(user => !props.members.includes(user.id)))
let searchTimer: ReturnType<typeof setTimeout> | undefined

async function load(): Promise<void> {
  try {
    users.value = (await fetchUserPage({ q: search.value.trim(), offset: 0, limit: SHOWN })).rows
  } catch (caught) {
    users.value = []
    error.value = errorText(caught)
  }
}

watch(() => props.open, open => {
  if (!open) return
  search.value = ''
  userId.value = null
  role.value = 'user'
  error.value = null
  void load()
}, { immediate: true })

watch(search, () => {
  clearTimeout(searchTimer)
  searchTimer = setTimeout(() => void load(), SEARCH_DELAY_MS)
})

async function add(): Promise<void> {
  if (userId.value === null) return
  busy.value = true
  error.value = null
  try {
    await grantMember(props.workspace, userId.value, role.value)
    emit('added')
  } catch (caught) {
    error.value = errorText(caught)
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <Modal :open="open" title="Add a member" @close="emit('close')">
    <form class="workspace-form" @submit.prevent="add">
      <fieldset class="pick-field">
        <legend class="filter-label">Who</legend>
        <input v-model="search" type="search" class="search-input" placeholder="Search by name or email" aria-label="Search users" />
        <div class="pick-list">
          <label v-for="user in candidates" :key="user.id" class="pick-option">
            <input v-model="userId" type="radio" name="memberUser" :value="user.id" />
            <span>{{ user.name }}</span>
            <span v-if="user.email" class="record-id">{{ user.email }}</span>
          </label>
          <p v-if="candidates.length === 0" class="form-hint">No one else matches: people appear here once they have signed in.</p>
        </div>
      </fieldset>
      <label class="form-field">
        <span class="filter-label">Role</span>
        <select v-model="role" class="member-role-input">
          <option value="user">User: reads its environments, simulations and impact</option>
          <option value="admin">Admin: also edits them and the workspace's settings</option>
        </select>
      </label>
      <span v-if="error" class="form-error" role="alert">{{ error }}</span>
      <div class="form-actions">
        <button class="btn-apply member-add" type="submit" :disabled="userId === null || busy">{{ busy ? 'Adding…' : 'Add' }}</button>
        <button class="btn-reset" type="button" @click="emit('close')">Cancel</button>
      </div>
    </form>
  </Modal>
</template>
