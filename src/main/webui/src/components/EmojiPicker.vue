<script setup lang="ts">
import { useDropdown } from '@/layout/useDropdown'

/** An emoji, picked among common ones or typed, or two capital letters or digits: none when empty. */
withDefaults(defineProps<{ label: string; maxlength?: number }>(), { maxlength: 16 })
const emoji = defineModel<string>({ required: true })

/* Space-separated: an emoji may span several code points */
const SECTIONS = [
  { name: 'Environment', emojis: '🌱 🌿 🌳 🌍 🌊 ♻️ ☀️ ⚡' },
  { name: 'IT & Tech', emojis: '💻 🖥️ ☁️ 💾 📡 🔌 🔋 🛠️ ⚙️ 🔧 🔩 🧰 🧩 📦' },
  { name: 'Research', emojis: '🧪 🔬 🧬 🧠 🤖 💡 🔭 🎓' },
  { name: 'Security and alerts', emojis: '🛡️ 🔒 🔑 🚦 🚧 ✅ 🚨 🔔' },
  { name: 'Data & Documents', emojis: '📊 📈 📉 💹 🧮 🗓️ ⏱️ 🔍 📁 🗂️ 📋 📄 📑 🗃️ 🗄️ 📚' },
  { name: 'Buildings', emojis: '💼 🏢 🏬 🏦 🏛️ 🏭 🏗️ 🏠' },
  { name: 'Miscellaneous', emojis: '🔥 ❄️ 🌙 ⭐ 💎 🔷 🔶 🏔️' },
  { name: 'Colours', emojis: '🔴 🟠 🟡 🟢 🔵 🟣 ⚫ ⚪' },
  { name: 'Communication', emojis: '📣 💬 📬 ✉️ 📞 🤝 👥 🌐' },
  { name: 'Finance', emojis: '💰 💳 💶 💵 💷 🧾 ⚖️ 🏷️' },
  { name: 'Goals', emojis: '🎯 🏁 🏆 📌 🧭 🗺️' },
  {
    name: 'Animals',
    emojis: '🐵 🐒 🦍 🦧 🐶 🐕 🦮 🐕‍🦺 🐩 🐺 🦊 🦝 🐱 🐈 🐈‍⬛ 🦁 🐯 🐅 🐆 🐴 🫎 🫏 🐎 🦄 🦓 🦌 🦬 🐮 🐂 🐃 🐄 🐷 '
      + '🐖 🐗 🐏 🐑 🐐 🐪 🐫 🦙 🦒 🐘 🦣 🦏 🦛 🐭 🐁 🐀 🐹 🐰 🐇 🐿️ 🦫 🦔 🦇 🐻 🐻‍❄️ 🐨 🐼 🦥 🦦 🦨 🦘 🦡 '
      + '🦃 🐔 🐓 🐣 🐤 🐥 🐦 🐧 🕊️ 🦅 🦆 🦢 🦉 🦤 🦩 🦚 🦜 🐦‍⬛ 🪿 🐦‍🔥 🐸 🐊 🐢 🦎 🐍 🐲 🐉 🦕 🦖 '
      + '🐳 🐋 🐬 🦭 🐟 🐠 🐡 🦈 🐙 🪼 🪸 🦀 🦞 🦐 🦑 🦪 🐌 🦋 🐛 🐜 🐝 🪲 🐞 🦗 🪳 🕷️ 🦂 🦟 🪰 🪱',
  },
  {
    name: 'Vehicles',
    emojis: '🚂 🚃 🚄 🚅 🚆 🚇 🚈 🚊 🚝 🚞 🚋 🚌 🚍 🚎 🚐 🚑 🚒 🚓 🚔 🚕 🚖 🚗 🚘 🚙 🛻 🚚 🚛 🚜 🏎️ 🏍️ 🛵 🦽 🦼 🛺 🚲 🛴 🛹 🛼 '
      + '⛵ 🛶 🚤 🛳️ ⛴️ 🛥️ 🚢 ✈️ 🛩️ 🛫 🛬 🪂 🚁 🚟 🚠 🚡 🛰️ 🚀 🛸',
  },
].map(section => ({ name: section.name, emojis: section.emojis.split(' ') }))
const { open, root } = useDropdown()

function pick(value: string): void {
  emoji.value = value
  open.value = false
}

const EMOJI = /\p{Extended_Pictographic}|\p{Regional_Indicator}|⃣/u
const segmenter = new Intl.Segmenter()

/* One emoji, or up to two capital letters or digits: the kind just typed replaces the other */
function sanitize(typed: string, previous: string): string {
  const graphemes = [...segmenter.segment(typed)].map(part => part.segment)
  const emojis = graphemes.filter(grapheme => EMOJI.test(grapheme))
  const characters = graphemes.filter(grapheme => !EMOJI.test(grapheme)).join('')
    .toUpperCase().replace(/[^A-Z0-9]/g, '').slice(0, 2)
  if (emojis.length > 0 && !(characters && EMOJI.test(previous)))
    return emojis.find(candidate => candidate !== previous) ?? emojis[0]
  return characters
}

function onInput(event: Event): void {
  const input = event.target as HTMLInputElement
  emoji.value = sanitize(input.value, emoji.value)
  /* The model may not change, e.g. a third letter, so the field is reset by hand */
  input.value = emoji.value
}
</script>

<template>
  <div ref="root" class="emoji-picker">
    <button
      class="emoji-picker-trigger"
      type="button"
      :aria-label="emoji ? `${label}: ${emoji}` : `${label}: none`"
      aria-haspopup="dialog"
      :aria-expanded="open"
      @click="open = !open"
    >
      <span v-if="emoji">{{ emoji }}</span>
      <svg v-else width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
        <circle cx="12" cy="12" r="10" />
        <path d="M8 14s1.5 2 4 2 4-2 4-2" />
        <path d="M9 9h.01M15 9h.01" />
      </svg>
    </button>
    <div v-if="open" class="emoji-picker-panel" role="dialog" :aria-label="label">
      <div class="emoji-picker-sections">
        <div v-for="section in SECTIONS" :key="section.name" role="group" :aria-label="section.name">
          <span class="emoji-picker-heading" aria-hidden="true">{{ section.name }}</span>
          <div class="emoji-picker-grid">
            <button
              v-for="option in section.emojis"
              :key="option"
              class="emoji-picker-option"
              :class="{ picked: option === emoji }"
              type="button"
              :aria-label="option"
              @click="pick(option)"
            >{{ option }}</button>
          </div>
        </div>
      </div>
      <div class="emoji-picker-foot">
        <input
          :value="emoji"
          type="text"
          :maxlength="maxlength"
          autocapitalize="characters"
          spellcheck="false"
          placeholder="Any emoji, or two letters"
          :aria-label="`${label}, any emoji or two letters or digits`"
          @input="onInput"
        />
        <button class="btn-reset" type="button" @click="pick('')">No icon</button>
      </div>
    </div>
  </div>
</template>
