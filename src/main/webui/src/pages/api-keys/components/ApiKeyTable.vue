<script setup lang="ts">
import type { ApiKeyInfo } from '@/domain/access'
import { apiKeyStatus } from '@/pages/api-keys/apiKeyExpiry'
import DataTable from '@/components/DataTable.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'

/** A page of keys matching the filters; the `pager` slot goes below the table. */
defineProps<{keys: ApiKeyInfo[]; loading?: boolean; canViewAll?: boolean}>()
const emit = defineEmits<{ revoke: [key: ApiKeyInfo] }>()
/** Every user's keys instead of the caller's own, offered with `canViewAll`. */
const showAll = defineModel<boolean>('showAll', { default: false })
const skeletonRows = [0, 1, 2, 3, 4]
const search = defineModel<string>('search', { default: '' })
const activeOnly = defineModel<boolean>('activeOnly', { default: true })
const dateFormatter = new Intl.DateTimeFormat(undefined, { year: 'numeric', month: 'short', day: 'numeric', timeZone: 'UTC' })

function formatDate(value: string | null): string {
  return value ? dateFormatter.format(new Date(value)) : '—'
}

function statusLabel(key: ApiKeyInfo): string {
  const status = apiKeyStatus(key)
  return `${status[0].toUpperCase()}${status.slice(1)}`
}

function requestRevoke(key: ApiKeyInfo): void {
  if (window.confirm(`Revoke "${key.name}"? Anything using it will stop working immediately.`)) emit('revoke', key)
}
</script>

<template>
  <DataTable :title="showAll ? 'All keys' : 'Your keys'">
    <template #controls>
      <input v-model="search" type="search" class="search-input" placeholder="Filter by name or owner" aria-label="Filter keys by name or owner" />
      <label class="form-check"><input v-model="activeOnly" type="checkbox" /><span>Active only</span></label>
      <label v-if="canViewAll" class="form-check"><input v-model="showAll" type="checkbox" /><span>All users</span></label>
    </template>
    <table>
      <thead><tr><th>Name</th><th>Permissions</th><th>Owner</th><th>Created</th><th>Expires</th><th>Last used</th><th>Status</th><th></th></tr></thead>
      <tbody>
        <template v-if="loading">
          <tr v-for="row in skeletonRows" :key="row">
            <td v-for="cell in 8" :key="cell"><SkeletonBlock :width="cell === 1 ? '100px' : '64px'" height="12px"/></td>
          </tr>
        </template>
        <template v-else>
        <tr v-for="key in keys" :key="key.id" :class="{ inactive: apiKeyStatus(key) !== 'active' }">
          <td class="name">{{ key.name }}</td>
          <td><div class="apikey-perms"><span v-for="permission in key.permissions" :key="permission" class="apikey-perm">{{ permission }}</span></div></td>
          <td>{{ key.owner ?? '—' }}</td>
          <td>{{ formatDate(key.createdAt) }}</td>
          <td>{{ key.expiresAt ? formatDate(key.expiresAt) : 'Never' }}</td>
          <td>{{ formatDate(key.lastUsedAt) }}</td>
          <td><span class="apikey-status" :class="apiKeyStatus(key)">{{ statusLabel(key) }}</span></td>
          <td><button v-if="apiKeyStatus(key) === 'active'" class="btn-danger" type="button" @click="requestRevoke(key)">Revoke</button></td>
        </tr>
        </template>
      </tbody>
    </table>
    <div v-if="!loading && keys.length === 0" class="table-empty">{{ search ? 'No key matches these filters.' : activeOnly ? 'No active key.' : 'No keys yet.' }}</div>
    <slot name="pager" />
  </DataTable>
</template>
