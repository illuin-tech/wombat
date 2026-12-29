<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { errorText } from '@/services/api/client'
import { deleteSecret, fetchSecrets } from '@/services/api/secrets'
import { useAppInfo } from '@/services/auth/session'
import { asUserDate } from '@/services/format/formatters'
import { useAsync } from '@/services/tools/useAsync'
import ConfirmDeleteDialog from '@/components/ConfirmDeleteDialog.vue'
import DataTable from '@/components/DataTable.vue'
import NoticeCard from '@/components/NoticeCard.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import PageHead from '@/layout/PageHead.vue'
import SecretDialog from '@/pages/secrets/components/SecretDialog.vue'

const { appInfo } = useAppInfo()
const listing = useAsync(fetchSecrets)
const editing = ref(false)
/** The secret to replace, `null` to add one. */
const replaced = ref<string | null>(null)
const removed = ref<string | null>(null)
const deleting = ref(false)
const deleteError = ref<string | null>(null)
const skeletonRows = [0, 1, 2]

function edit(key: string | null): void {
  replaced.value = key
  editing.value = true
}

function saved(): void {
  editing.value = false
  void listing.run()
}

function askDelete(key: string): void {
  deleteError.value = null
  removed.value = key
}

async function confirmDelete(): Promise<void> {
  deleting.value = true
  deleteError.value = null
  try {
    await deleteSecret(removed.value!)
    removed.value = null
    void listing.run()
  } catch (caught) {
    deleteError.value = errorText(caught)
  } finally {
    deleting.value = false
  }
}

onMounted(listing.run)
</script>

<template>
  <div class="main">
    <div class="list-head">
      <PageHead title="Secrets">
        The credentials your assets use. Their values are never shown again once saved.
        Those from the environment, files or a read-only Vault are not listed here, and a secret saved here is used instead of one of theirs with the same name.
      </PageHead>
      <button class="btn-apply" type="button" id="newSecret" @click="edit(null)">Add a secret</button>
    </div>

    <NoticeCard v-if="appInfo && !appInfo.auth.enabled" title="Authentication is disabled" tone="warning">
      Anyone who can reach this dashboard can add, replace and delete these secrets (see doc/access-control.md).
    </NoticeCard>
    <div v-if="listing.error.value" class="form-error" role="alert">{{ errorText(listing.error.value) }}</div>

    <DataTable title="Secrets">
      <table>
        <thead><tr><th>Name</th><th>Created</th><th>Updated</th><th></th></tr></thead>
        <tbody>
          <template v-if="listing.data.value">
            <tr v-for="secret in listing.data.value" :key="secret.key" class="secret-row">
              <td class="name mono">{{ secret.key }}</td>
              <td>{{ asUserDate(secret.createdAt) }}</td>
              <td>{{ asUserDate(secret.updatedAt) }}</td>
              <td class="record-row-actions">
                <button class="btn-link-inline secret-replace" type="button" :aria-label="`Replace ${secret.key}`" @click="edit(secret.key)">Replace</button>
                <button class="btn-link-inline secret-delete" type="button" :aria-label="`Delete ${secret.key}`" @click="askDelete(secret.key)">Delete</button>
              </td>
            </tr>
          </template>
          <template v-else-if="!listing.error.value">
            <tr v-for="row in skeletonRows" :key="row">
              <td v-for="cell in 4" :key="cell"><SkeletonBlock :width="cell === 1 ? '140px' : '72px'" height="12px" /></td>
            </tr>
          </template>
        </tbody>
      </table>
      <div v-if="listing.data.value?.length === 0" class="table-empty">No secrets yet.</div>
    </DataTable>

    <SecretDialog :open="editing" :replaced="replaced" @close="editing = false" @saved="saved" />
    <ConfirmDeleteDialog
      :open="removed !== null"
      title="Delete a secret"
      :expected="removed ?? ''"
      :busy="deleting"
      :error="deleteError"
      @close="removed = null"
      @confirm="confirmDelete"
    >
      The assets using this secret stop being measured, unless the environment, files or a read-only Vault hold one with the same name.
      Wombat cannot bring its value back.
    </ConfirmDeleteDialog>
  </div>
</template>
