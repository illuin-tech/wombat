<script setup lang="ts">
import { computed, ref, watch, watchEffect } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { workspaceBadge, type WorkspaceInfo } from '@/domain/workspace'
import { fetchWorkspace, fetchWorkspacePage } from '@/services/api/workspaces'
import { can, canHere } from '@/services/auth/permissions'
import { useAppInfo } from '@/services/auth/session'
import { currentWorkspace, currentWorkspaceInfo as current, sectionOf, workspaceLocation } from '@/services/tools/workspace'
import { useDropdown } from '@/layout/useDropdown'

/** How many workspaces the list shows: past them, the search narrows it. */
const SHOWN = 20
const SEARCH_DELAY_MS = 200
const DEFAULT_TITLE = 'Wombat — Environmental Impact'

const route = useRoute()
const router = useRouter()
const { appInfo } = useAppInfo()
const { open, root } = useDropdown()
const search = ref('')
const workspaces = ref<WorkspaceInfo[]>([])
const total = ref(0)
const canEnterDefault = computed(() => can(appInfo.value?.user, 'ui.dashboard.read'))
const canManage = computed(() => can(appInfo.value?.user, 'ui.workspaces.manage'))
const canManageCurrent = computed(() => currentWorkspace.value !== null && canHere(appInfo.value?.user, 'api.workspace.manage'))
const showDefault = computed(() => canEnterDefault.value && search.value.trim() === '')
let searchTimer: ReturnType<typeof setTimeout> | undefined

async function load(): Promise<void> {
  try {
    const page = await fetchWorkspacePage({ q: search.value.trim(), offset: 0, limit: SHOWN })
    workspaces.value = page.rows
    total.value = page.total
  } catch {
    workspaces.value = []
    total.value = 0
  }
}

watch(open, isOpen => {
  if (isOpen) void load()
})

watch(search, () => {
  clearTimeout(searchTimer)
  searchTimer = setTimeout(() => void load(), SEARCH_DELAY_MS)
})

/* The title names the current workspace; its id stands in until, or unless, it loads */
watch(currentWorkspace, async workspace => {
  current.value = null
  if (workspace === null) return
  try {
    const loaded = await fetchWorkspace(workspace)
    if (currentWorkspace.value === workspace) current.value = loaded
  } catch {
    current.value = null
  }
}, { immediate: true })

watchEffect(() => {
  document.title = currentWorkspace.value === null ? DEFAULT_TITLE : `Wombat — ${current.value?.name ?? currentWorkspace.value}`
})

function pick(workspace: string | null): void {
  open.value = false
  search.value = ''
  void router.push(workspaceLocation(sectionOf(route.name), {}, undefined, workspace))
}

function pickFirst(): void {
  if (showDefault.value) pick(null)
  else if (workspaces.value[0]) pick(workspaces.value[0].id)
}
</script>

<template>
  <div ref="root" class="header-nav-menu workspace-switcher" :class="{ open }">
    <button
      id="workspaceSwitcher"
      class="header-home"
      type="button"
      aria-haspopup="menu"
      :aria-expanded="open"
      aria-controls="workspaceMenu"
      title="Switch workspace"
      @click="open = !open"
    >
      <img src="/icons/wombat-large-mask.png" alt="Wombat" class="header-logo" />
      <h1 v-if="currentWorkspace === null">Wombat<span class="header-tagline"> — <span>Environmental Impact</span></span></h1>
      <h1 v-else class="workspace-title">
        <span class="workspace-badge" aria-hidden="true">{{ workspaceBadge({ name: current?.name ?? currentWorkspace, icon: current?.icon }) }}</span>
        {{ current?.name ?? currentWorkspace }}
      </h1>
      <svg class="header-nav-chevron" width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
        <path d="M6 9l6 6 6-6" />
      </svg>
    </button>
    <div id="workspaceMenu" class="header-nav-dropdown workspace-menu" role="menu">
      <label class="workspace-search">
        <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          <circle cx="11" cy="11" r="7" />
          <path d="M21 21l-4.35-4.35" />
        </svg>
        <input v-model="search" type="search" placeholder="Search workspaces" aria-label="Search workspaces" @keydown.enter.prevent="pickFirst" />
      </label>
      <button v-if="showDefault" class="header-nav-item workspace-item" type="button" role="menuitem" @click="pick(null)">
        <svg class="workspace-icon" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          <path d="M3 10.5 12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6h-6v6H4a1 1 0 0 1-1-1z" />
        </svg>
        <span class="workspace-name">Default workspace</span>
        <svg v-if="currentWorkspace === null" class="workspace-current" width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round" aria-label="Current workspace">
          <path d="M20 6 9 17l-5-5" />
        </svg>
      </button>
      <button v-for="workspace in workspaces" :key="workspace.id" class="header-nav-item workspace-item" type="button" role="menuitem" @click="pick(workspace.id)">
        <span class="workspace-badge" aria-hidden="true">{{ workspaceBadge(workspace) }}</span>
        <span class="workspace-name">{{ workspace.name }}</span>
        <svg v-if="workspace.id === currentWorkspace" class="workspace-current" width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round" aria-label="Current workspace">
          <path d="M20 6 9 17l-5-5" />
        </svg>
      </button>
      <p v-if="total > workspaces.length" class="workspace-hint">Refine the search to see the {{ total - workspaces.length }} others.</p>
      <p v-else-if="workspaces.length === 0 && !showDefault" class="workspace-hint">No workspace matches.</p>
      <RouterLink
        v-if="canManageCurrent"
        class="header-nav-item workspace-manage"
        :to="{ name: 'workspace-settings', params: { workspace: currentWorkspace } }"
        role="menuitem"
        @click="open = false"
      >
        <svg class="workspace-icon" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          <path d="M4 21v-7M4 10V3M12 21v-9M12 8V3M20 21v-5M20 12V3M1 14h6M9 8h6M17 16h6" />
        </svg>
        Workspace settings
      </RouterLink>
      <RouterLink v-if="canManage" class="header-nav-item workspace-manage" :class="{ 'workspace-manage-next': canManageCurrent }" to="/workspaces" role="menuitem" @click="open = false">
        <svg class="workspace-icon" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          <circle cx="12" cy="12" r="3" />
          <path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06A1.65 1.65 0 0 0 4.68 15a1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06A1.65 1.65 0 0 0 9 4.68a1.65 1.65 0 0 0 1-1.51V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06A1.65 1.65 0 0 0 19.4 9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 1 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z" />
        </svg>
        Manage workspaces
      </RouterLink>
    </div>
  </div>
</template>
