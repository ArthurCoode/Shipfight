<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ApiError, api } from '../api/http'
import type { DuelInvite } from '../api/types'
import VersusTrack from '../components/VersusTrack.vue'
import AppIcon from '../components/ui/AppIcon.vue'
import EmptyState from '../components/ui/EmptyState.vue'
import ErrorState from '../components/ui/ErrorState.vue'
import { explain, starterUrl, tierLabel } from '../lib/labels'
import { useArenaStore } from '../stores/arena'
import { useAuthStore } from '../stores/auth'

const props = defineProps<{ code: string }>()
const router = useRouter()
const auth = useAuthStore()
const arena = useArenaStore()
const invite = ref<DuelInvite | null>(null)
const error = ref<string | null>(null)
const closed = ref(false)
const joining = ref(false)
const path = `/api/duels/${encodeURIComponent(props.code)}`

function fail(e: unknown) {
  closed.value = e instanceof ApiError && (e.code === 'INVITE_NOT_FOUND' || e.code === 'DUEL_FULL')
  error.value = explain(e)
}

async function load() {
  error.value = null
  try {
    invite.value = await api.get<DuelInvite>(path)
    if (invite.value.joined) {
      await router.replace({ name: 'match', params: { id: invite.value.matchId } })
    }
  } catch (e) {
    fail(e)
  }
}
onMounted(load)

// Entrar é um clique (POST): abrir ou pré-visualizar o link não pode ocupar a vaga.
async function join() {
  joining.value = true
  error.value = null
  try {
    const { matchId } = await api.post<{ matchId: string }>(`${path}/join`)
    arena.stale()
    await router.push({ name: 'match', params: { id: matchId } })
  } catch (e) {
    fail(e)
  } finally {
    joining.value = false
  }
}
</script>

<template>
  <div class="invite">
    <EmptyState v-if="closed" icon="lock" :title="error ?? ''" text="Peça um link novo a quem convidou você.">
      <RouterLink class="btn sm" :to="{ name: 'play' }">Encontrar partida</RouterLink>
    </EmptyState>
    <div v-else-if="!invite && !error" class="skeleton" style="height: 380px" />
    <ErrorState v-else-if="!invite" :text="error ?? ''" @retry="load" />
    <section v-else class="panel card">
      <VersusTrack state="found" :me="auth.user?.displayName ?? ''" :rival="invite.hostName" :meReady="false" />
      <h1>{{ invite.hostName }} desafiou você</h1>
      <dl>
        <div><dt>Desafio</dt><dd>{{ invite.kitTitle }}</dd></div>
        <div><dt>Linguagem e faixa</dt><dd>{{ invite.languageLabel }}, {{ tierLabel[invite.tier] }}</dd></div>
        <div><dt>Rating</dt><dd>{{ invite.ranked ? 'Vale rating' : 'Treino, não altera' }}</dd></div>
      </dl>
      <p v-if="error" class="alert bad" role="alert"><AppIcon name="alert" /> {{ error }}</p>
      <div class="actions">
        <button class="btn primary lg" type="button" :disabled="joining" @click="join">{{ joining ? 'Entrando…' : 'Aceitar o duelo' }}</button>
        <a class="btn lg" :href="starterUrl(invite.kitId, invite.language)" download><AppIcon name="download" /> Baixar starter</a>
      </div>
    </section>
  </div>
</template>

<style scoped>
.invite { max-width: 760px; margin-inline: auto; padding-top: clamp(0rem, 6vh, 4rem); }
.card { display: grid; gap: 1.5rem; text-align: center; padding: clamp(1.5rem, 5vw, 3rem); }
dl { display: grid; grid-template-columns: repeat(3, 1fr); border-block: 1px solid var(--line); }
dl > div { padding: 1rem .5rem; } dl > div + div { border-left: 1px solid var(--line); }
dt { color: var(--silver-2); font-size: .84rem; } dd { color: var(--white); font-weight: 600; }
.actions { display: flex; flex-wrap: wrap; justify-content: center; gap: .75rem; }
@media (max-width: 560px) { dl { grid-template-columns: 1fr; } dl > div + div { border-left: 0; border-top: 1px solid var(--line); } .actions .btn { width: 100%; } }
</style>
