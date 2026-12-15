<script setup lang="ts">
import { computed } from 'vue'
import { RouterView, useRoute } from 'vue-router'
import AppLayout from '@/layout/AppLayout.vue'
import HeaderNav from '@/layout/HeaderNav.vue'
import HeaderMeta from '@/layout/HeaderMeta.vue'
import UserMenu from '@/layout/UserMenu.vue'
import { workspaceOf } from '@/services/tools/workspace'

const route = useRoute()
/* A page shown in another workspace starts over: the same page component would keep the other workspace's data */
const viewKey = computed(() => {
  const workspace = workspaceOf(route)
  return workspace === null ? 'default' : `w:${workspace}`
})
</script>

<template>
  <AppLayout>
    <template #nav>
      <HeaderNav />
    </template>
    <template #headerExtra>
      <HeaderMeta />
    </template>
    <template #userMenu>
      <UserMenu />
    </template>
    <RouterView :key="viewKey" />
  </AppLayout>
</template>
