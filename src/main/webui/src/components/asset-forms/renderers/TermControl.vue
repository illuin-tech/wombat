<template>
  <control-wrapper
    v-bind="controlWrapper"
    :styles="styles"
    :is-focused="isFocused"
    :applied-options="appliedOptions"
  >
    <div class="af-term">
      <input
        :id="control.id + '-input'"
        :class="styles.control.input"
        :style="vocabulary ? { paddingRight: `calc(${vocabulary.length}ch + ${isWombat(vocabulary) ? 44 : 28}px)` } : undefined"
        :value="text"
        :disabled="!control.enabled"
        role="combobox"
        aria-autocomplete="list"
        :aria-expanded="open"
        :aria-controls="control.id + '-suggestions'"
        :aria-activedescendant="open && active >= 0 ? optionId(active) : undefined"
        :aria-describedby="vocabulary ? control.id + '-vocabulary' : undefined"
        autocomplete="off"
        spellcheck="false"
        @input="onInput"
        @focus="onFocus"
        @blur="onBlur"
        @keydown="onKeydown"
      />
      <span v-if="vocabulary" :id="control.id + '-vocabulary'" class="vocabulary-tag af-term-tag" :class="{ 'wombat-mark': isWombat(vocabulary) }">{{ vocabulary }}</span>
      <ul v-show="open" :id="control.id + '-suggestions'" ref="list" class="af-term-suggestions" role="listbox">
        <li
          v-for="(suggestion, index) in suggestions"
          :id="optionId(index)"
          :key="suggestion.term"
          class="af-term-suggestion"
          :class="{ active: index === active }"
          role="option"
          :aria-selected="index === active"
          @mousedown.prevent="pick(suggestion)"
          @mousemove="active = index"
        >
          <span class="af-term-key">{{ suggestion.key }}</span>
          <span class="af-term-vocabulary" :class="{ 'vocabulary-tag wombat-mark': isWombat(suggestion.vocabulary) }">{{ suggestion.vocabulary }}</span>
        </li>
      </ul>
    </div>
  </control-wrapper>
</template>

<script lang="ts">
import { and, isStringControl, rankWith, schemaMatches, type ControlElement, type RankedTester } from '@jsonforms/core'
import { rendererProps, useJsonFormsControl, type RendererProps } from '@jsonforms/vue'
import { ControlWrapper, useVanillaControl } from '@jsonforms/vue-vanilla'
import { useDebounceFn } from '@vueuse/core'
import { computed, defineComponent, inject, nextTick, ref, watch } from 'vue'
import { isWombat, termParts, type TermEntry } from '@/domain/term'
import { TERM_FORMATS } from '../ajv'
import { TERM_SUGGESTER_KEY } from '../termSuggester'

/**
 * A term, e.g. a model, its provider or a cloud instance type: any is accepted, the terms the modules know are
 * suggested as the user types, by their key and vocabulary.
 * The field shows a term's key, its vocabulary as a tag: typing drops the tag, the text being no term of it any more.
 * The suggestions are listed as the server ranks them, which a datalist does not do: browsers filter its options
 * by their own rules, e.g. Safari keeps those starting with the input, and hides `ecologits:claude-…` from `claude`.
 */
const TermControl = defineComponent({
  name: 'TermControl',
  components: { ControlWrapper },
  props: { ...rendererProps<ControlElement>() },
  setup(props: RendererProps<ControlElement>) {
    const input = useVanillaControl(useJsonFormsControl(props), target => target.value || undefined)
    const suggester = inject(TERM_SUGGESTER_KEY, null)
    const suggestions = ref<TermEntry[]>([])
    const active = ref(-1)
    const dismissed = ref(false)
    const list = ref<HTMLElement | null>(null)
    const open = computed(() => input.isFocused.value && !dismissed.value && suggestions.value.length > 0)
    const text = ref('')
    const vocabulary = ref<string | null>(null)
    /* What the field last wrote: a change from elsewhere, e.g. a reset, is shown split again */
    let written: unknown
    let latest = 0

    watch(() => input.control.value.data, data => {
      if (data === written) return
      const parts = termParts((data as string | undefined) ?? '')
      text.value = parts.key
      vocabulary.value = parts.vocabulary
    }, { immediate: true })

    function write(value: string | undefined): void {
      written = value
      input.handleChange(input.control.value.path, value)
    }

    const suggest = useDebounceFn(async (query: string, call: number) => {
      const found = await suggester!(input.control.value.schema.format as string, query)
      if (call !== latest) return
      suggestions.value = found
      active.value = -1
    }, 250)

    function lookUp(query: string): void {
      if (!suggester) return
      dismissed.value = false
      void suggest(query, ++latest)
    }

    function optionId(index: number): string {
      return `${input.control.value.id}-suggestion-${index}`
    }

    function pick(suggestion: TermEntry): void {
      text.value = suggestion.key
      vocabulary.value = suggestion.vocabulary
      write(suggestion.term)
      dismissed.value = true
    }

    async function moveTo(index: number): Promise<void> {
      active.value = index
      await nextTick()
      /* jsdom has no scrollIntoView */
      list.value?.children[index]?.scrollIntoView?.({ block: 'nearest' })
    }

    function onInput(event: Event): void {
      const value = (event.target as HTMLInputElement).value
      text.value = value
      vocabulary.value = null
      write(value || undefined)
      lookUp(value)
    }

    function onFocus(): void {
      input.isFocused.value = true
      lookUp(text.value)
    }

    function onBlur(): void {
      input.isFocused.value = false
      active.value = -1
    }

    function onKeydown(event: KeyboardEvent): void {
      const count = suggestions.value.length
      if (event.key === 'ArrowDown' && count > 0) {
        event.preventDefault()
        dismissed.value = false
        void moveTo(open.value ? (active.value + 1) % count : 0)
      }
      else if (event.key === 'ArrowUp' && open.value) {
        event.preventDefault()
        void moveTo(active.value <= 0 ? count - 1 : active.value - 1)
      }
      else if (event.key === 'Enter' && open.value && active.value >= 0) {
        event.preventDefault()
        pick(suggestions.value[active.value])
      }
      else if (event.key === 'Escape' && open.value) {
        /* Closes the list, not the modal holding the form */
        event.stopPropagation()
        dismissed.value = true
      }
    }

    return { ...input, isWombat, text, vocabulary, suggestions, active, open, list, optionId, pick, onInput, onFocus, onBlur, onKeydown }
  },
})

export default TermControl

export const tester: RankedTester = rankWith(5, and(isStringControl, schemaMatches(schema => typeof schema.format === 'string' && TERM_FORMATS.includes(schema.format))))
</script>
