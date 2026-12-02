<template>
  <control-wrapper
    v-bind="controlWrapper"
    :styles="styles"
    :is-focused="isFocused"
    :applied-options="appliedOptions"
  >
    <input
      :id="control.id + '-input'"
      :class="styles.control.input"
      :value="control.data"
      :disabled="!control.enabled"
      :list="suggestions.length > 0 ? control.id + '-suggestions' : undefined"
      autocomplete="off"
      spellcheck="false"
      @input="onInput"
      @focus="isFocused = true"
      @blur="isFocused = false"
    />
    <datalist v-if="suggestions.length > 0" :id="control.id + '-suggestions'">
      <option v-for="suggestion in suggestions" :key="suggestion" :value="suggestion" />
    </datalist>
  </control-wrapper>
</template>

<script lang="ts">
import { and, isStringControl, rankWith, schemaMatches, type ControlElement, type RankedTester } from '@jsonforms/core'
import { rendererProps, useJsonFormsControl, type RendererProps } from '@jsonforms/vue'
import { ControlWrapper, useVanillaControl } from '@jsonforms/vue-vanilla'
import { computed, defineComponent } from 'vue'
import { TERM_FORMATS } from '../ajv'

/**
 * A term, e.g. a model, its provider or a cloud instance type: any is accepted, the terms the modules know are suggested.
 */
const TermControl = defineComponent({
  name: 'TermControl',
  components: { ControlWrapper },
  props: { ...rendererProps<ControlElement>() },
  setup(props: RendererProps<ControlElement>) {
    const input = useVanillaControl(useJsonFormsControl(props), target => target.value || undefined)
    const suggestions = computed(() => {
      /* JSON Forms types the schema as draft 4 or 7, which have no examples */
      const examples = (input.control.value.schema as { examples?: unknown }).examples
      return Array.isArray(examples) ? examples.filter((example): example is string => typeof example === 'string') : []
    })

    function onInput(event: Event): void {
      input.handleChange(input.control.value.path, (event.target as HTMLInputElement).value || undefined)
    }

    return { ...input, suggestions, onInput }
  },
})

export default TermControl

export const tester: RankedTester = rankWith(5, and(isStringControl, schemaMatches(schema => typeof schema.format === 'string' && TERM_FORMATS.includes(schema.format))))
</script>
