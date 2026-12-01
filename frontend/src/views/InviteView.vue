<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ApiError, api } from '../api/http'
import type { DuelInvite } from '../api/types'

const props = defineProps<{ code: string }>()
const router = useRouter()
const invite = ref<DuelInvite | null>(null)
const error = ref<string | null>(null)
const joining = ref(false)
const path = `/api/duels/${encodeURIComponent(props.code)}`

const messages: Record<string, string> = {
  INVITE_NOT_FOUND: 'Este convite não existe ou já foi encerrado.',
  DUEL_FULL: 'Este duelo já tem dois jogadores.',
}

function explain(e: unknown) {
  return e instanceof ApiError ? (messages[e.code] ?? e.message) : 'Não foi possível falar com o servidor.'
}

onMounted(async () => {
  try {
    invite.value = await api.get<DuelInvite>(path)
    if (invite.value.joined) {
      await router.replace({ name: 'match', params: { id: invite.value.matchId } })
    }
  } catch (e) {
    error.value = explain(e)
  }
})

// Entrar é um clique (POST): abrir ou pré-visualizar o link não pode ocupar a vaga.
async function join() {
  joining.value = true
  error.value = null
  try {
    const { matchId } = await api.post<{ matchId: string }>(`${path}/join`)
    await router.push({ name: 'match', params: { id: matchId } })
  } catch (e) {
    error.value = explain(e)
  } finally {
    joining.value = false
  }
}
</script>

<template>
  <section class="panel stack" style="max-width: 520px; margin: 3rem auto">
    <p v-if="!invite && !error" class="muted">Carregando convite…</p>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <template v-if="invite">
      <h1>{{ invite.hostName }} desafiou você</h1>
      <p class="muted">
        {{ invite.kitTitle }} · faixa {{ invite.tier }} ·
        {{ invite.ranked ? 'vale rating' : 'treino, não altera o rating' }}
      </p>
      <a class="button" :href="`/api/kits/${invite.kitId}/starter.zip`" download>Baixar starter</a>
      <button class="primary" :disabled="joining" @click="join">{{ joining ? 'Entrando…' : 'Aceitar o duelo' }}</button>
    </template>
    <RouterLink to="/">Ir para o lobby</RouterLink>
  </section>
</template>
