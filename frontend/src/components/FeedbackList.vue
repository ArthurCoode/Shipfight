<script setup lang="ts">
import type { FeedbackMessage } from '../api/types'

defineProps<{ messages: FeedbackMessage[] }>()

const icons: Record<FeedbackMessage['type'], string> = {
  ALL_PASSED: '✅', REGRESSION: '↩️', TIMEOUT: '⏱️', INVALID_OUTPUT: '🧾', CRASHED: '💥', RUNNER_ABORTED: '⛔', HINT: '💡',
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
      <span aria-hidden="true">{{ icons[message.type] }}</span>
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
.feedback { list-style: none; margin: .5rem 0 0; padding: 0; display: flex; flex-direction: column; gap: .35rem; }
.feedback li { display: flex; gap: .5rem; align-items: flex-start; padding: .45rem .6rem; border-radius: 8px; background: var(--panel); border: 1px solid var(--border); font-size: .9rem; }
.feedback li.ALL_PASSED { border-color: #3fb95066; }
.feedback li.REGRESSION, .feedback li.CRASHED { border-color: #f8514966; }
.feedback li.TIMEOUT, .feedback li.INVALID_OUTPUT, .feedback li.RUNNER_ABORTED { border-color: #d2992266; }
.feedback li.HINT { border-color: #4f9cf966; }
</style>
