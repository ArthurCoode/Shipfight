<script setup lang="ts">
import { computed, ref } from 'vue'
import type { MatchSnapshot } from '../api/types'
import AppIcon from './ui/AppIcon.vue'

// A sala do duelo antes da rodada 1: link de convite, quem entrou e quem está pronto.
const props = defineProps<{ match: MatchSnapshot; busy: boolean }>()
defineEmits<{ ready: []; cancel: [] }>()

const link = computed(() => `${window.location.origin}/convite/${props.match.inviteCode}`)
const copied = ref(false)
const status = computed(() => {
  const { opponent, ready } = props.match
  if (!opponent) return 'Aguardando o adversário entrar pelo seu convite.'
  if (ready && opponent.ready) return 'Os dois estão prontos. Iniciando a rodada 1.'
  if (ready) return `Você está pronto. Aguardando ${opponent.displayName}.`
  if (opponent.ready) return `${opponent.displayName} está pronto e espera por você.`
  return `${opponent.displayName} entrou na sala.`
})

async function copy() {
  try {
    await navigator.clipboard.writeText(link.value)
    copied.value = true
    setTimeout(() => (copied.value = false), 2500)
  } catch {
    copied.value = false // sem permissão: o campo continua selecionável
  }
}
</script>

<template>
  <div class="room">
    <p class="status" role="status"><span class="dot" :class="{ pulse: !match.ready || !match.opponent?.ready }" /> {{ status }}</p>
    <div v-if="!match.opponent" class="invite">
      <label class="field">
        Link do convite
        <input class="input mono" :value="link" readonly @focus="($event.target as HTMLInputElement).select()" />
      </label>
      <button class="btn copy" type="button" @click="copy"><AppIcon :name="copied ? 'check' : 'copy'" /> {{ copied ? 'Link copiado' : 'Copiar link' }}</button>
      <p class="muted small">Quem tiver o link pode entrar. A sala expira em 1 hora se a partida não começar.</p>
    </div>
    <template v-else>
      <p class="muted small">A rodada 1 começa para os dois, com o mesmo prazo, assim que ambos estiverem prontos.</p>
      <button class="btn primary lg" type="button" :disabled="match.ready || busy" @click="$emit('ready')">
        {{ match.ready ? 'Aguardando o adversário…' : 'Estou pronto' }}
      </button>
    </template>
    <p class="muted small">{{ match.ranked ? 'Este duelo vale rating.' : 'Desafio de treino: este duelo não altera o rating.' }}</p>
    <button class="btn danger" type="button" :disabled="busy" @click="$emit('cancel')">Cancelar a sala</button>
  </div>
</template>

<style scoped>
.room { display: grid; gap: 1rem; justify-items: center; text-align: center; }
.status { display: inline-flex; align-items: center; gap: .7rem; font: 600 1.125rem/1.4 var(--display); color: var(--white); }
.status .dot { color: var(--ember); }
.invite { width: 100%; display: grid; grid-template-columns: minmax(0, 1fr) auto; gap: .6rem; text-align: left; align-items: end; }
.invite .input { font-size: .9rem; }
.copy { min-height: 48px; min-width: 158px; }
.invite p { grid-column: 1 / -1; }
@media (max-width: 560px) { .invite { grid-template-columns: minmax(0, 1fr); } .room > .btn { width: 100%; } }
</style>
