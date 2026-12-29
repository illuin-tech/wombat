<script setup lang="ts">
import { computed, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import { can, canHere, settingsLinks } from '@/services/auth/permissions'
import { workspaceLocation } from '@/services/tools/workspace'
import { useAppInfo } from '@/services/auth/session'
import { useDropdown } from '@/layout/useDropdown'
import { lastDashboardLocation } from '@/pages/impact/model/useDashboardQuery'

const { appInfo } = useAppInfo()
const route = useRoute()
const links = computed(() => settingsLinks(appInfo.value?.user, appInfo.value))
const onEnvironments = computed(() => typeof route.name === 'string' && route.name.startsWith('environment'))
const onMonitor = computed(() => route.name === 'home' || route.name === 'impact' || onEnvironments.value)
const showEnvironments = computed(() => canHere(appInfo.value?.user, 'ui.environments.read'))
const onSimulations = computed(() => typeof route.name === 'string' && route.name.startsWith('simulation'))
const showSimulations = computed(() => canHere(appInfo.value?.user, 'ui.simulations.read'))
const onEncyclopaedia = computed(() => typeof route.name === 'string' && route.name.startsWith('encyclopaedia'))
const showEncyclopaedia = computed(() => can(appInfo.value?.user, 'ui.encyclopaedia.read'))
const inSettings = computed(() => links.value.some(link => route.path === link.to || route.path.startsWith(`${link.to}/`)))
const { open, root } = useDropdown()
const { open: menuOpen, root: menuRoot } = useDropdown()
watch(() => route.fullPath, () => { menuOpen.value = false })
</script>

<template>
  <div v-if="links.length > 0" ref="menuRoot" class="header-nav-bar" :class="{ open: menuOpen }">
    <button
      class="header-nav-burger"
      id="mainNavTrigger"
      type="button"
      aria-label="Menu"
      :aria-expanded="menuOpen"
      aria-controls="mainNav"
      @click="menuOpen = !menuOpen"
    >
      <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3 6h18M3 12h18M3 18h18" /></svg>
    </button>
    <nav class="header-nav" id="mainNav" aria-label="Main">
      <div v-if="showEnvironments" class="header-nav-menu header-nav-hover" id="monitorMenu">
        <RouterLink class="header-nav-link header-nav-trigger" :class="{ current: onMonitor }" :to="lastDashboardLocation" id="monitorLink">
          <svg class="header-nav-icon" width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><polyline points="22 12 18 12 15 21 9 3 6 12 2 12" /></svg>
          Monitor
          <svg class="header-nav-chevron" width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round">
            <path d="M6 9l6 6 6-6" />
          </svg>
        </RouterLink>
        <div class="header-nav-dropdown">
          <RouterLink class="header-nav-item" :to="workspaceLocation('environments')" :aria-current="onEnvironments ? 'page' : undefined" id="environmentsLink">
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
              <path d="M12 2 2 7l10 5 10-5-10-5z" />
              <path d="m2 17 10 5 10-5" />
              <path d="m2 12 10 5 10-5" />
            </svg>
            Environments
          </RouterLink>
        </div>
      </div>
      <RouterLink v-else class="header-nav-link" :to="lastDashboardLocation" :aria-current="onMonitor ? 'page' : undefined" id="monitorLink">
        <svg class="header-nav-icon" width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><polyline points="22 12 18 12 15 21 9 3 6 12 2 12" /></svg>
        Monitor
      </RouterLink>
      <RouterLink v-if="showSimulations" class="header-nav-link" :to="workspaceLocation('simulations')" :aria-current="onSimulations ? 'page' : undefined" id="simulationsLink">
        <svg class="header-nav-icon" width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M9 3h6" /><path d="M10 3v6l-5.5 10a1.5 1.5 0 0 0 1.3 2h12.4a1.5 1.5 0 0 0 1.3-2L14 9V3" /><path d="M7.5 15h9" /></svg>
        Simulate
      </RouterLink>
      <RouterLink v-if="showEncyclopaedia" class="header-nav-link" :to="{ name: 'encyclopaedia' }" :aria-current="onEncyclopaedia ? 'page' : undefined" id="encyclopaediaLink">
        <svg class="header-nav-icon" width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M2 3h6a4 4 0 0 1 4 4v14a3 3 0 0 0-3-3H2z" /><path d="M22 3h-6a4 4 0 0 0-4 4v14a3 3 0 0 1 3-3h7z" /></svg>
        Encyclopaedia
      </RouterLink>
      <div ref="root" class="header-nav-menu" :class="{ open }" id="settingsMenu">
        <button
          class="header-nav-link header-nav-trigger"
          :class="{ current: inSettings }"
          id="settingsMenuTrigger"
          type="button"
          aria-haspopup="menu"
          :aria-expanded="open"
          aria-controls="settingsMenuDropdown"
          @click="open = !open"
        >
          <svg class="header-nav-icon" width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="3" /><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06A1.65 1.65 0 0 0 4.68 15a1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06A1.65 1.65 0 0 0 9 4.68a1.65 1.65 0 0 0 1-1.51V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06A1.65 1.65 0 0 0 19.4 9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 1 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z" /></svg>
          Settings
          <svg class="header-nav-chevron" width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round">
            <path d="M6 9l6 6 6-6" />
          </svg>
        </button>
        <div class="header-nav-dropdown" id="settingsMenuDropdown" role="menu">
          <RouterLink v-for="link in links" :key="link.to" class="header-nav-item" :to="link.to" role="menuitem" @click="open = false">
            <svg v-if="link.icon === 'users'" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
              <path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2" />
              <circle cx="9" cy="7" r="4" />
              <path d="M23 21v-2a4 4 0 0 0-3-3.87" />
              <path d="M16 3.13a4 4 0 0 1 0 7.75" />
            </svg>
            <svg v-else-if="link.icon === 'modules'" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
              <rect x="3" y="3" width="7" height="7" rx="1" />
              <rect x="14" y="3" width="7" height="7" rx="1" />
              <rect x="3" y="14" width="7" height="7" rx="1" />
              <rect x="14" y="14" width="7" height="7" rx="1" />
            </svg>
            <svg v-else-if="link.icon === 'workers'" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
              <rect x="2" y="2" width="20" height="8" rx="2" />
              <rect x="2" y="14" width="20" height="8" rx="2" />
              <path d="M6 6h.01M6 18h.01" />
            </svg>
            <svg v-else-if="link.icon === 'secrets'" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
              <rect x="3" y="11" width="18" height="11" rx="2" />
              <path d="M7 11V7a5 5 0 0 1 10 0v4" />
            </svg>
            <svg v-else-if="link.icon === 'workspaces'" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
              <path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z" />
            </svg>
            <svg v-else width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
              <circle cx="7.5" cy="15.5" r="5.5" />
              <path d="M21 2l-9.6 9.6" />
              <path d="M15.5 7.5l3 3L22 7l-3-3" />
            </svg>
            {{ link.label }}
          </RouterLink>
        </div>
      </div>
    </nav>
  </div>
</template>
