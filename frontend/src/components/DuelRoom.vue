<script setup lang="ts">
import { computed, ref } from 'vue'
import type { MatchSnapshot } from '../api/types'

// A sala do duelo antes da rodada 1: link de convite, quem entrou e quem está pronto.
const props = defineProps<{ match: MatchSnapshot; busy: boolean }>()
defineEmits<{ ready: []; cancel: [] }>()

const link = computed(() => `${window.location.origin}/convite/${props.match.inviteCode}`)
const copied = ref(false)

async function copy() {
  try {
    await navigator.clipboard.writeText(link.value)
    copied.value = true
  } catch {
    copied.value = false // sem permissão: o campo continua selecionável
  }
}
</script>

<template>
  <div class="stack">
    <p class="muted small">
      {{ match.ranked ? 'Este duelo vale rating.' : 'Kit de treino: este duelo não altera o rating.' }}
    </p>
    <template v-if="!match.opponent">
      <label>
        Envie este link ao adversário
        <input :value="link" readonly @focus="($event.target as HTMLInputElement).select()" />
      </label>
      <button @click="copy">{{ copied ? 'Link copiado' : 'Copiar link' }}</button>
      <p class="muted" aria-live="polite">Aguardando o adversário entrar…</p>
    </template>
    <template v-else>
      <ul class="players" aria-live="polite">
        <li><strong>Você</strong> <span class="badge" :class="match.ready ? 'DONE' : 'PENDING'">{{ match.ready ? 'pronto' : 'aguardando' }}</span></li>
        <li><strong>{{ match.opponent.displayName }}</strong> <span class="badge" :class="match.opponent.ready ? 'DONE' : 'PENDING'">{{ match.opponent.ready ? 'pronto' : 'aguardando' }}</span></li>
      </ul>
      <p class="muted small">A rodada 1 começa para os dois assim que ambos estiverem prontos.</p>
      <button class="primary" :disabled="match.ready || busy" @click="$emit('ready')">
        {{ match.ready ? 'Aguardando o adversário…' : 'Estou pronto' }}
      </button>
    </template>
    <button class="danger" :disabled="busy" @click="$emit('cancel')">Cancelar a sala</button>
  </div>
</template>

<style scoped>
.players { list-style: none; margin: 0; padding: 0; }
.players li { display: flex; gap: .6rem; align-items: center; padding: .25rem 0; }
</style>
