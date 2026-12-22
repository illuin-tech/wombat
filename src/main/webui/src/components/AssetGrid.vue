<script setup lang="ts" generic="T extends AssetInfo">
import { assetFamily, assetTypeName, displayName, type ActivityRegime, type AssetInfo, type AssetType } from '@/domain/environment'
import AssetTypeTag from '@/components/AssetTypeTag.vue'
import LockBadge from '@/components/LockBadge.vue'
import RegimePill from '@/components/RegimePill.vue'
import TimestampInfo from '@/components/TimestampInfo.vue'
import WorkerChip from '@/components/WorkerChip.vue'

/**
 * The assets of an environment or a simulation as cards; the `badges` slot adds to each one's tags. Clicking a card
 * opens it; with `history`, a button next to its lock opens its history.
 */
const props = withDefaults(defineProps<{
  assets: T[]
  typesByName: ReadonlyMap<string, AssetType>
  /** Whether the environment is provisioned, which locks all its assets. */
  locked?: boolean
  canAdd: boolean
  emptyText?: string
  history?: boolean
}>(), {
  locked: false,
  emptyText: 'No assets.',
  history: false,
})
const emit = defineEmits<{ open: [asset: T]; add: []; history: [asset: T] }>()
defineSlots<{ badges?: (props: { asset: T }) => unknown }>()

/** Left out when the regime is not known */
function knownRegime(asset: AssetInfo): ActivityRegime | null {
  const name = assetTypeName(asset)
  const regime = name ? props.typesByName.get(name)?.regime : undefined
  return regime && regime !== 'UNKNOWN' ? regime : null
}
</script>

<template>
  <div class="asset-grid">
    <!-- The card opens on a click anywhere; its name is the button keyboards reach, which the history button is not inside -->
    <div
      v-for="asset in assets"
      :key="asset.id"
      class="asset-card"
      :class="{ disabled: asset.disabledAt }"
      @click="emit('open', asset)"
    >
      <span class="asset-card-head">
        <button class="asset-card-open asset-card-name" type="button">{{ displayName(asset) }}</button>
        <span class="asset-card-actions">
          <LockBadge v-if="locked || asset.provisioned" label="" />
          <button
            v-if="history"
            class="asset-card-history"
            type="button"
            title="History"
            :aria-label="`History of ${displayName(asset)}`"
            @click.stop="emit('history', asset)"
          >
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3 12a9 9 0 1 0 3-6.7L3 8" /><path d="M3 3v5h5" /><path d="M12 7v5l3 2" /></svg>
          </button>
        </span>
      </span>
      <code class="asset-card-id">{{ asset.id }}</code>
      <span class="asset-card-tags">
        <AssetTypeTag :family="assetFamily(asset, typesByName)" />
        <RegimePill v-if="knownRegime(asset)" :regime="knownRegime(asset)!" />
        <span v-if="asset.inferredProfile" class="status-chip" title="The hardware is inferred by the asset's module rather than declared">Inferred profile</span>
        <span v-if="asset.disabledAt" class="status-chip">Disabled</span>
        <WorkerChip v-if="asset.owner" :worker="asset.owner" />
        <slot name="badges" :asset="asset" />
      </span>
      <code v-if="assetTypeName(asset)" class="tech-name">{{ assetTypeName(asset) }}</code>
      <span v-else class="asset-card-type">Unknown type</span>
      <TimestampInfo class="asset-card-time" :updated-at="asset.updatedAt" />
    </div>
    <button v-if="canAdd" class="asset-card asset-card-add" type="button" @click="emit('add')">
      <span class="asset-card-plus" aria-hidden="true">+</span>
      <span>Add an asset</span>
    </button>
    <p v-if="assets.length === 0 && !canAdd" class="table-empty">{{ emptyText }}</p>
  </div>
</template>
