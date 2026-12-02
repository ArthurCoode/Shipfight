<script setup lang="ts">
import type { FeedbackMessage } from '../api/types'
import AppIcon, { type IconName } from './ui/AppIcon.vue'

defineProps<{ messages: FeedbackMessage[] }>()

const icons: Record<FeedbackMessage['type'], IconName> = {
  ALL_PASSED: 'check', REGRESSION: 'history', TIMEOUT: 'clock', INVALID_OUTPUT: 'alert', CRASHED: 'x', RUNNER_ABORTED: 'alert', HINT: 'bulb',
}

/**
 * "O caso `x` excedeu..." → partes de texto e de código. Sem v-html: cada parte vira um nó de
 * texto (ou um <code>), então nada do conteúdo é interpretado como HTML.
 */
function parts(text: string): { code: boolean; value: string }[] {
  return text.split('`').map((value, index) => ({ code: index % 2 === 1, value }))
}
</script>

<template>
  <ul v-if="messages.length" class="feedback">
    <li v-for="(message, index) in messages" :key="index" :class="message.type">
      <AppIcon :name="icons[message.type]" :size="17" />
      <span>
        <template v-for="(part, i) in parts(message.text)" :key="i">
          <code v-if="part.code">{{ part.value }}</code>
          <template v-else>{{ part.value }}</template>
        </template>
      </span>
    </li>
  </ul>
</template>

<style scoped>
.feedback { display: grid; gap: .6rem; }
li { display: flex; gap: .65rem; align-items: flex-start; font-size: .9rem; line-height: 1.5; overflow-wrap: anywhere; }
.icon { margin-top: .2rem; color: var(--silver-2); }
.ALL_PASSED .icon { color: var(--ok); }
.REGRESSION .icon, .CRASHED .icon, .INVALID_OUTPUT .icon, .RUNNER_ABORTED .icon, .TIMEOUT .icon { color: var(--bad); }
.HINT .icon { color: var(--ember); }
code { font-size: .84em; color: var(--white); }
</style>
