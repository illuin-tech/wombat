<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { Permission } from '@/domain/access'
import { workspaceBadge, type WorkspaceInfo } from '@/domain/workspace'
import { fetchWorkspacePage } from '@/services/api/workspaces'
import { canIn } from '@/services/auth/permissions'
import { useAppInfo } from '@/services/auth/session'
import Modal from '@/components/Modal.vue'
import NoticeCard from '@/components/NoticeCard.vue'

/**
 * Moves something out of the workspace `from` into another, among those where the user holds every one of
 * `permissions`. Given `expected`, the move waits for it to be typed, as deletions do. Given `alternative`, e.g. after a
 * refusal, a second action offers it to the same workspace.
 */
const props = withDefaults(defineProps<{
  open: boolean
  title: string
  from: string | null
  permissions: Permission[]
  action?: string
  busyAction?: string
  expected?: string | null
  busy?: boolean
  error?: string | null
  alternative?: string | null
}>(), { action: 'Move', busyAction: 'Moving…', expected: null, busy: false, error: null, alternative: null })
const emit = defineEmits<{ close: []; confirm: [to: string | null]; alternative: [to: string | null] }>()

const SHOWN = 20
const SEARCH_DELAY_MS = 200

const { appInfo } = useAppInfo()
const search = ref('')
const workspaces = ref<WorkspaceInfo[]>([])
const total = ref(0)
/* `undefined` until a workspace is picked: `null` is the default one */
const to = ref<string | null | undefined>(undefined)
const typed = ref('')
let searchTimer: ReturnType<typeof setTimeout> | undefined

const allowedIn = (workspace: string | null) => props.permissions.every(permission => canIn(appInfo.value?.user, permission, workspace))
const offerDefault = computed(() => props.from !== null && search.value.trim() === '' && allowedIn(null))
const options = computed(() => workspaces.value.filter(workspace => workspace.id !== props.from && allowedIn(workspace.id)))
const target = computed(() => to.value === null ? 'the default workspace' : workspaces.value.find(workspace => workspace.id === to.value)?.name ?? to.value)
const ready = computed(() => to.value !== undefined && (props.expected === null || typed.value === props.expected) && !props.busy)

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

watch(() => props.open, open => {
  if (!open) return
  search.value = ''
  to.value = undefined
  typed.value = ''
  void load()
}, { immediate: true })

watch(search, () => {
  clearTimeout(searchTimer)
  searchTimer = setTimeout(() => void load(), SEARCH_DELAY_MS)
})

function confirm(): void {
  if (ready.value) emit('confirm', to.value as string | null)
}
</script>

<template>
  <Modal :open="open" :title="title" :warning="expected !== null" @close="emit('close')">
    <form class="move-dialog" @submit.prevent="confirm">
      <div class="move-dialog-text"><slot :target="target" :to="to" /></div>

      <fieldset class="pick-field">
        <legend class="filter-label">Move to</legend>
        <input v-model="search" type="search" class="search-input" placeholder="Search workspaces" aria-label="Search workspaces" />
        <div class="pick-list">
          <label v-if="offerDefault" class="pick-option">
            <input v-model="to" type="radio" name="moveTarget" :value="null" />
            <span class="workspace-badge" aria-hidden="true">
              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
                <path d="M3 10.5 12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6h-6v6H4a1 1 0 0 1-1-1z" />
              </svg>
            </span>
            Default workspace
          </label>
          <label v-for="workspace in options" :key="workspace.id" class="pick-option">
            <input v-model="to" type="radio" name="moveTarget" :value="workspace.id" />
            <span class="workspace-badge" aria-hidden="true">{{ workspaceBadge(workspace) }}</span>
            {{ workspace.name }}
          </label>
          <p v-if="!offerDefault && options.length === 0" class="form-hint">No workspace you can move to matches.</p>
          <p v-else-if="total > workspaces.length" class="form-hint">Refine the search to see the {{ total - workspaces.length }} others.</p>
        </div>
      </fieldset>

      <NoticeCard v-if="to === null" title="The default workspace is open to everyone" tone="warning">
        Every role on the instance sees what is in the default workspace.
      </NoticeCard>

      <label v-if="expected !== null" class="form-field">
        <span class="filter-label">Type <code>{{ expected }}</code> to confirm</span>
        <input v-model="typed" type="text" class="confirm-delete-input" autocomplete="off" spellcheck="false" :aria-label="`Type ${expected} to confirm`" />
      </label>
      <span v-if="error" class="form-error" role="alert">{{ error }}</span>
      <div class="form-actions">
        <button v-if="alternative" class="move-dialog-alternative btn-apply" type="button" :disabled="!ready" @click="emit('alternative', to as string | null)">{{ alternative }}</button>
        <button v-else class="move-dialog-submit" :class="expected === null ? 'btn-apply' : 'btn-danger'" type="submit" :disabled="!ready">{{ busy ? busyAction : action }}</button>
        <button class="btn-reset" type="button" @click="emit('close')">Cancel</button>
      </div>
    </form>
  </Modal>
</template>
