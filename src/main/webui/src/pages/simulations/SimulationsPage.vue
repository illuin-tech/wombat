<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { sourceEnvironmentRemoved, type SimulationInfo, type SimulationSummary } from '@/domain/simulation'
import { errorText } from '@/services/api/client'
import { fetchSimulationPage } from '@/services/api/simulations'
import { canHere } from '@/services/auth/permissions'
import { workspaceLocation } from '@/services/tools/workspace'
import { useAppInfo } from '@/services/auth/session'
import { LIST_PAGE_SIZES, useFilter, usePagedListing } from '@/services/tools/usePage'
import DataTable from '@/components/DataTable.vue'
import ListPager from '@/components/ListPager.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import TimestampInfo from '@/components/TimestampInfo.vue'
import PageHead from '@/layout/PageHead.vue'
import DuplicateSimulationDialog from '@/pages/simulations/components/DuplicateSimulationDialog.vue'

const router = useRouter()
const { appInfo } = useAppInfo()
const { input: search, value: query } = useFilter('q')
const { listing, offset, size } = usePagedListing(slice => fetchSimulationPage({ q: query.value, ...slice }), query)
const duplicated = ref<SimulationSummary | null>(null)
const canManage = computed(() => canHere(appInfo.value?.user, 'ui.simulations.manage') && canHere(appInfo.value?.user, 'api.simulation.write'))
const skeletonRows = [0, 1, 2]

function open(simulation: { id: string }): void {
  void router.push(workspaceLocation('simulation', { id: simulation.id }))
}

function onDuplicated(simulation: SimulationInfo): void {
  duplicated.value = null
  open(simulation)
}
</script>

<template>
  <div class="main">
    <div class="list-head">
      <PageHead title="Simulations" description="A sandbox for estimating system impacts, you can work from copies of real assets or definitions written from scratch." />
      <RouterLink v-if="canManage" class="btn-apply btn-link" :to="workspaceLocation('simulation-create')" id="newSimulation">New simulation</RouterLink>
    </div>

    <div v-if="listing.error.value" class="form-error" role="alert">{{ errorText(listing.error.value) }}</div>

    <DataTable title="Simulations">
      <template #controls>
        <input v-model="search" type="search" class="search-input" placeholder="Filter by name" aria-label="Filter simulations by name" />
      </template>
      <table class="record-table">
        <thead><tr><th>Name</th><th>Source environment</th><th>Assets</th><th>Updated</th><th></th></tr></thead>
        <tbody>
          <template v-if="listing.loading.value && !listing.data.value">
            <tr v-for="row in skeletonRows" :key="row">
              <td v-for="cell in 5" :key="cell"><SkeletonBlock :width="cell === 1 ? '140px' : '64px'" height="12px" /></td>
            </tr>
          </template>
          <template v-else-if="listing.data.value">
            <tr
              v-for="simulation in listing.data.value.rows"
              :key="simulation.id"
              class="record-row"
              tabindex="0"
              @click="open(simulation)"
              @keydown.enter="open(simulation)"
            >
              <td class="name">
                <span class="record-row-name">{{ simulation.name }}</span>
                <code class="record-id">{{ simulation.id }}</code>
              </td>
              <td>
                <span v-if="sourceEnvironmentRemoved(simulation)" class="record-row-none">Source environment removed</span>
                <span v-else-if="simulation.sourceEnvironmentName">{{ simulation.sourceEnvironmentName }}</span>
                <span v-else class="record-row-none">None</span>
              </td>
              <td>{{ simulation.assetCount }}</td>
              <td><TimestampInfo :updated-at="simulation.updatedAt" /></td>
              <td class="record-row-actions">
                <button v-if="canManage" class="btn-link-inline sim-duplicate-action" type="button" @click.stop="duplicated = simulation">Duplicate</button>
              </td>
            </tr>
          </template>
        </tbody>
      </table>
      <div v-if="listing.data.value && listing.data.value.total === 0" class="table-empty">
        {{ query ? 'No simulation matches this filter.' : 'No simulations yet.' }}
      </div>
      <ListPager v-if="listing.data.value && listing.data.value.total > LIST_PAGE_SIZES[0]" :offset="offset" :shown="listing.data.value.rows.length" :total="listing.data.value.total" :size="size" :sizes="LIST_PAGE_SIZES" @page="offset = $event" @size="size = $event" />
    </DataTable>

    <DuplicateSimulationDialog :source="duplicated" @close="duplicated = null" @duplicated="onDuplicated" />
  </div>
</template>
