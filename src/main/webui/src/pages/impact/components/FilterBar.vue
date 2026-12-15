<script setup lang="ts">
import {computed, ref, watch} from 'vue'
import {useRouter} from 'vue-router'
import type {ServicesSelection} from '@/pages/impact/model/servicesQuery'
import type {AssetInfo, LiveEnvironment} from '@/domain/environment'
import {encodeFilters, includedServices} from '@/pages/impact/model/dashboard'
import {applyServices, datesQuery} from '@/pages/impact/model/useDashboardQuery'
import DropdownPicker from '@/components/DropdownPicker.vue'
import DateRangePicker from '@/components/DateRangePicker.vue'
import {canHere} from '@/services/auth/permissions'
import {workspaceLocation} from '@/services/tools/workspace'
import {useAppInfo} from '@/services/auth/session'

const props = defineProps<{
  environments: LiveEnvironment[]
  environmentId: string
  assets: AssetInfo[]
  services: string[]
  selection: ServicesSelection
  from: string
  to: string
  maxSpanMs: number
  environmentsLoading?: boolean
  assetsLoading?: boolean
  servicesLoading?: boolean
}>()
const emit = defineEmits<{reset: []}>()
const router = useRouter()
const {appInfo} = useAppInfo()
const canConfigure = computed(() => canHere(appInfo.value?.user, 'ui.environments.read'))
const environmentId = ref(props.environmentId)
const from = ref(props.from)
const to = ref(props.to)
const assetIds = ref<string[]>([])
const serviceValues = ref<string[]>([])
const environmentOptions = computed(() => props.environments.map(environment => ({value: environment.id, label: environment.name ?? environment.id})))
const assetOptions = computed(() => props.assets.map(asset => ({
  value: asset.id,
  label: `${asset.name && asset.name !== asset.id ? `${asset.name} — ` : ''}${asset.id}${asset.namespace ? ` / ${asset.namespace}` : ''}`,
  badge: asset.owner ?? undefined,
})))
const environmentSummary = computed(() => props.environmentsLoading ? 'Loading environments…' : props.environments.find(environment => environment.id === environmentId.value)?.name ?? environmentId.value)
const assetSummary = computed(() => props.assetsLoading ? 'Loading assets…' : `${assetIds.value.length} / ${props.assets.length} assets`)
const serviceSummary = computed(() => props.servicesLoading ? 'Loading services…' : `${serviceValues.value.length} / ${props.services.length} services`)

function sync(): void {
  environmentId.value = props.environmentId
  from.value = props.from
  to.value = props.to
  const assetIdsFromRoute = [...props.selection.keys()].filter(id => props.assets.some(asset => asset.id === id))
  assetIds.value = assetIdsFromRoute.length === 0 ? props.assets.map(asset => asset.id) : assetIdsFromRoute
  serviceValues.value = includedServices(props.services, props.selection)
}

watch(() => [props.environmentId, props.from, props.to, props.selection, props.services, props.assets], sync, {deep: true, immediate: true})

function selectEnvironment(values: string[]): void {
  const selected = values[0]
  if (!selected || selected === environmentId.value) return
  environmentId.value = selected
  void router.push(workspaceLocation('impact', {environment: selected}, datesQuery(from.value, to.value)))
}

/** Puts the picked dates in the URL, skipping the navigation when they did not change. */
function applyDates(): void {
  if (from.value !== props.from || to.value !== props.to)
    void router.push(workspaceLocation('impact', {environment: environmentId.value}, datesQuery(from.value, to.value)))
}

/** The picker emits `from` then `to`, so the range is complete, and applied right away, once `to` arrives. */
function selectDates(value: string): void {
  to.value = value
  applyDates()
}

function applySelection(services: string[]): void {
  applyServices(environmentId.value, services)
  applyDates()
}

function selectAssets(values: string[]): void {
  assetIds.value = values
  applySelection(values)
}

function apply(): void {
  const selectedServices = props.services.filter(service => serviceValues.value.includes(service))
  const services = encodeFilters(assetIds.value, selectedServices, props.services)
  applySelection(services)
}
</script>

<template>
  <form id="filterForm" class="filter-bar" method="get" action="" @submit.prevent="apply">
    <div class="filter-group date-range-group">
      <span class="filter-label">Date range</span>
      <DateRangePicker v-model:from="from" :to="to" :max-span-ms="maxSpanMs" @update:to="selectDates" />
    </div>
    <div class="filter-group">
      <span class="filter-label">Environment</span>
      <div class="picker-addon">
        <DropdownPicker picker-id="envPicker" input-name="environment" label="Environment" :options="environmentOptions" :model-value="[environmentId]" :summary="environmentSummary" :multiple="false" :disabled="environmentsLoading || environments.length === 0" @update:model-value="selectEnvironment" />
        <RouterLink v-if="canConfigure" id="envConfigure" class="picker-addon-button" :to="workspaceLocation('environment', {id: environmentId})" title="Configure the environment" aria-label="Configure the environment">
          <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="3" /><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 1 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z" /></svg>
        </RouterLink>
      </div>
    </div>
    <div class="filter-group">
      <span class="filter-label">Assets</span>
      <DropdownPicker picker-id="assetPicker" input-name="assets" label="Assets" :options="assetOptions" :model-value="assetIds" :summary="assetSummary" :disabled="assetsLoading || assets.length === 0" @update:model-value="selectAssets" />
    </div>
    <div class="filter-group">
      <span class="filter-label">Services</span>
      <DropdownPicker picker-id="servicePicker" input-name="containers" label="Services" :options="services.map(service => ({value: service, label: service}))" :model-value="serviceValues" :summary="serviceSummary" :disabled="servicesLoading || services.length === 0" searchable actions @update:model-value="serviceValues = $event" />
    </div>
    <button class="btn-apply" type="submit">Apply</button>
    <button id="btnReset" class="btn-reset" type="button" @click="emit('reset')">Reset</button>
  </form>
</template>
