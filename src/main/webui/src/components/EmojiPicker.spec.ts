import { afterEach, describe, expect, it } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import { ref } from 'vue'
import EmojiPicker from './EmojiPicker.vue'

let wrapper: VueWrapper

function render(initial: string) {
  const emoji = ref(initial)
  wrapper = mount(EmojiPicker, {
    props: { label: 'Icon', modelValue: emoji.value, 'onUpdate:modelValue': (value: string) => { emoji.value = value; void wrapper.setProps({ modelValue: value }) } },
    attachTo: document.body,
  })
  return emoji
}

afterEach(() => wrapper.unmount())

describe('EmojiPicker', () => {
  it('picks a common emoji, or none', async () => {
    const emoji = render('')

    await wrapper.find('.emoji-picker-trigger').trigger('click')
    await wrapper.find('.emoji-picker-option[aria-label="🐨"]').trigger('click')
    expect(emoji.value).toBe('🐨')
    expect(wrapper.find('.emoji-picker-panel').exists()).toBe(false)
    expect(wrapper.find('.emoji-picker-trigger').text()).toBe('🐨')

    await wrapper.find('.emoji-picker-trigger').trigger('click')
    await wrapper.find('.emoji-picker-foot .btn-reset').trigger('click')
    expect(emoji.value).toBe('')
  })

  it('takes any emoji typed', async () => {
    const emoji = render('🦘')

    await wrapper.find('.emoji-picker-trigger').trigger('click')
    await wrapper.find('.emoji-picker-foot input').setValue('🦦')
    expect(emoji.value).toBe('🦦')
  })

  it('keeps two capital letters or digits of what is typed', async () => {
    const emoji = render('')
    await wrapper.find('.emoji-picker-trigger').trigger('click')
    const input = wrapper.find<HTMLInputElement>('.emoji-picker-foot input')

    await input.setValue('a')
    expect(emoji.value).toBe('A')
    await input.setValue('a-7')
    expect(emoji.value).toBe('A7')
    await input.setValue('A7x')
    expect(emoji.value).toBe('A7')
    expect(input.element.value).toBe('A7')
    await input.setValue('!? é')
    expect(emoji.value).toBe('')
  })

  it('switches between an emoji and letters, whichever is typed last', async () => {
    const emoji = render('🦘')
    await wrapper.find('.emoji-picker-trigger').trigger('click')
    const input = wrapper.find('.emoji-picker-foot input')

    await input.setValue('🦘b')
    expect(emoji.value).toBe('B')
    await input.setValue('B🐨')
    expect(emoji.value).toBe('🐨')
    await input.setValue('🦦🐨')
    expect(emoji.value).toBe('🦦')
  })
})
