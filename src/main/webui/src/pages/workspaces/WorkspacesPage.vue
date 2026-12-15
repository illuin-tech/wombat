<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { workspaceBadge, type WorkspaceInfo } from '@/domain/workspace'
import { errorText } from '@/services/api/client'
import { fetchWorkspacePage } from '@/services/api/workspaces'
import { LIST_PAGE_SIZES, useFilter, usePagedListing } from '@/services/tools/usePage'
import { workspaceLocation } from '@/services/tools/workspace'
import DataTable from '@/components/DataTable.vue'
import ListPager from '@/components/ListPager.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import TimestampInfo from '@/components/TimestampInfo.vue'
import PageHead from '@/layout/PageHead.vue'
import NewWorkspaceDialog from '@/pages/workspaces/components/NewWorkspaceDialog.vue'

const router = useRouter()
const { input: search, value: query } = useFilter('q')
const { listing, offset, size, reload } = usePagedListing(
  slice => fetchWorkspacePage({ q: query.value, ...slice }),
  () => [query.value],
)
const creating = ref(false)
const skeletonRows = [0, 1, 2]

function openDefault(): void {
  void router.push(workspaceLocation('home', {}, undefined, null))
}

function open(workspace: string): void {
  void router.push({ name: 'workspace-settings', params: { workspace } })
}

function created(): void {
  creating.value = false
  void reload()
}
</script>

<template>
  <div class="main">
    <div class="list-head">
      <PageHead title="Workspaces" description="Workspaces group environments and simulations, and give their members access to them." />
      <button class="btn-apply" type="button" id="newWorkspace" @click="creating = true">New workspace</button>
    </div>

    <div v-if="listing.error.value" class="form-error" role="alert">{{ errorText(listing.error.value) }}</div>

    <DataTable title="Workspaces">
      <template #controls>
        <input v-model="search" type="search" class="search-input" placeholder="Filter by name" aria-label="Filter workspaces by name" />
      </template>
      <table class="record-table">
        <thead><tr><th>Name</th><th>Environments</th><th>Simulations</th><th>Updated</th></tr></thead>
        <tbody>
          <tr v-if="query === ''" class="record-row workspace-default-row" tabindex="0" @click="openDefault" @keydown.enter="openDefault">
            <td class="name">
              <span class="record-row-name">
                <span class="workspace-badge" aria-hidden="true">
                  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
                    <path d="M3 10.5 12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6h-6v6H4a1 1 0 0 1-1-1z" />
                  </svg>
                </span>
                Default workspace
              </span>
              <!-- Keeps the row as tall as those with an id -->
              <span class="record-id" aria-hidden="true">&nbsp;</span>
            </td>
            <td colspan="3">This is the default workspace, all users have access to it</td>
          </tr>
          <template v-if="!listing.error.value && !listing.data.value">
            <tr v-for="row in skeletonRows" :key="row">
              <td v-for="cell in 4" :key="cell"><SkeletonBlock :width="cell === 1 ? '140px' : '48px'" height="12px" /></td>
            </tr>
          </template>
          <template v-else-if="listing.data.value">
            <tr
              v-for="workspace in listing.data.value.rows"
              :key="workspace.id"
              class="record-row"
              tabindex="0"
              @click="open(workspace.id)"
              @keydown.enter="open(workspace.id)"
            >
              <td class="name">
                <span class="record-row-name">
                  <span class="workspace-badge" aria-hidden="true">{{ workspaceBadge(workspace) }}</span>
                  {{ workspace.name }}
                </span>
                <code class="record-id">{{ workspace.id }}</code>
              </td>
              <td>{{ workspace.environmentCount }}</td>
              <td>{{ workspace.simulationCount }}</td>
              <td><TimestampInfo :updated-at="workspace.updatedAt" /></td>
            </tr>
          </template>
        </tbody>
      </table>
      <div v-if="listing.data.value && listing.data.value.total === 0" class="table-empty">
        {{ query ? 'No workspace matches this filter.' : 'No workspaces yet.' }}
      </div>
      <ListPager v-if="listing.data.value && listing.data.value.total > LIST_PAGE_SIZES[0]" :offset="offset" :shown="listing.data.value.rows.length" :total="listing.data.value.total" :size="size" :sizes="LIST_PAGE_SIZES" @page="offset = $event" @size="size = $event" />
    </DataTable>

    <NewWorkspaceDialog :open="creating" @close="creating = false" @created="created" />
  </div>
</template>
