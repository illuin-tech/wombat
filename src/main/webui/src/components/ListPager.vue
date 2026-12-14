<script setup lang="ts">
import { pageText } from '@/services/tools/usePage'

/** Previous and Next over a list served a page at a time, with where the page sits in it; `sizes` offers the page sizes to pick from. */
defineProps<{ offset: number; shown: number; total: number; size: number; sizes?: readonly number[] }>()
const emit = defineEmits<{ page: [offset: number]; size: [size: number] }>()
</script>

<template>
  <div v-if="total > 0" class="list-pager">
    <span>{{ pageText(offset, shown, total) }}</span>
    <span class="list-pager-buttons">
      <label v-if="sizes" class="list-pager-size">
        Per page
        <select :value="size" @change="emit('size', Number(($event.target as HTMLSelectElement).value))">
          <option v-for="option in sizes" :key="option" :value="option">{{ option }}</option>
        </select>
      </label>
      <button class="btn-reset" type="button" :disabled="offset === 0" @click="emit('page', Math.max(0, offset - size))">Previous</button>
      <button class="btn-reset" type="button" :disabled="offset + size >= total" @click="emit('page', offset + size)">Next</button>
    </span>
  </div>
</template>
