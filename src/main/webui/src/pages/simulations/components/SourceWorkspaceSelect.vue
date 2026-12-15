<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { workspaceBadge, type WorkspaceInfo } from '@/domain/workspace'
import { fetchWorkspacePage } from '@/services/api/workspaces'
import { canIn } from '@/services/auth/permissions'
import { useAppInfo } from '@/services/auth/session'

/** The workspace to copy assets from, among those whose environments and assets the user reads: hidden when only one is. */
const workspace = defineModel<string | null>({ required: true })

/* shortcut: offers the first 200 workspaces by name, which the API caps a page at; add a search past that */
const SHOWN = 200

const { appInfo } = useAppInfo()
const named = ref<WorkspaceInfo[]>([])
const readable = (id: string | null) => (['api.environment.read', 'api.asset.read'] as const).every(permission => canIn(appInfo.value?.user, permission, id))
const options = computed(() => [
  ...(readable(null) ? [{ id: null, label: 'Default workspace' }] : []),
  ...named.value.filter(candidate => readable(candidate.id)).map(candidate => ({ id: candidate.id, label: `${workspaceBadge(candidate)} ${candidate.name}` })),
])

onMounted(async () => {
  try {
    named.value = (await fetchWorkspacePage({ q: '', offset: 0, limit: SHOWN })).rows
  } catch {
    named.value = []
  }
})
</script>

<template>
  <label v-if="options.length > 1" class="form-field">
    <span class="filter-label">Workspace</span>
    <select v-model="workspace" class="source-workspace">
      <option v-for="option in options" :key="option.id ?? ''" :value="option.id">{{ option.label }}</option>
    </select>
  </label>
</template>
