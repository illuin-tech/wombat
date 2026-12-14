<script setup lang="ts">
import type { UserInfo } from '@/domain/access'
import { asUserDate } from '@/services/format/formatters'
import DataTable from '@/components/DataTable.vue'
import UserRoleChip from '@/pages/users/components/UserRoleChip.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'

/** A page of users, `total` counting those matching the `search`; the `pager` slot goes below the table. */
defineProps<{users: UserInfo[]; total: number; canManage: boolean; pending?: boolean; loading?: boolean}>()
const search = defineModel<string>('search', { default: '' })
const skeletonRows = [0, 1, 2, 3, 4]
const emit = defineEmits<{ grant: [user: UserInfo, role: string]; remove: [user: UserInfo, role: string] }>()
</script>

<template>
  <DataTable :title="loading ? 'Users' : `${total} ${total === 1 ? 'user' : 'users'}`">
    <template #controls>
      <input v-model="search" type="search" class="search-input" placeholder="Filter by name or email" aria-label="Filter users by name or email" />
    </template>
    <table>
      <thead><tr><th>Name</th><th>Email</th><th>Roles</th><th v-if="canManage">Grant</th><th>First seen</th><th>Last seen</th></tr></thead>
      <tbody>
        <template v-if="loading">
          <tr v-for="row in skeletonRows" :key="row">
            <td v-for="cell in (canManage ? 6 : 5)" :key="cell"><SkeletonBlock :width="cell === 1 ? '110px' : '72px'" height="12px"/></td>
          </tr>
        </template>
        <template v-else>
        <tr v-for="user in users" :key="user.id">
          <td class="name">{{ user.name }}<span v-if="user.self" class="user-self">you</span></td>
          <td :class="{ muted: !user.email }">{{ user.email ?? '—' }}</td>
          <td>
            <div class="user-roles">
              <UserRoleChip v-for="role in user.roles" :key="role.role" :role="role" :user-name="user.name" :disabled="pending" @remove="emit('remove', user, $event)" />
              <span v-if="user.roles.length === 0" class="user-role none">no access</span>
            </div>
          </td>
          <td v-if="canManage"><div class="user-grants"><button v-for="role in user.grantableRoles" :key="role" class="user-grant" type="button" :disabled="pending" @click="emit('grant', user, role)">+ {{ role }}</button></div></td>
          <td>{{ asUserDate(user.createdAt) }}</td>
          <td>{{ asUserDate(user.lastSeenAt) }}</td>
        </tr>
        </template>
      </tbody>
    </table>
    <div v-if="!loading && total === 0" class="table-empty">{{ search ? 'No user matches this filter.' : 'No one has signed in yet.' }}</div>
    <slot name="pager" />
  </DataTable>
</template>
