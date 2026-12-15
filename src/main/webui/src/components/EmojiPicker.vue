<script setup lang="ts">
import { useDropdown } from '@/layout/useDropdown'

/** An emoji, picked among common ones or typed: none when empty. */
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
        <input v-model="emoji" type="text" :maxlength="maxlength" placeholder="Or type any emoji" :aria-label="`${label}, any emoji`" />
        <button class="btn-reset" type="button" @click="pick('')">No icon</button>
      </div>
    </div>
  </div>
</template>
