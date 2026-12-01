<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, toRef, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ApiError, api } from '../api/http'
import DuelRoom from '../components/DuelRoom.vue'
import GhostBar from '../components/GhostBar.vue'
import SubmissionList from '../components/SubmissionList.vue'
import UploadDropzone from '../components/UploadDropzone.vue'
import { renderMarkdown } from '../lib/markdown'
import { formatRemaining } from '../lib/serverClock'
import { useServerNow } from '../lib/useServerNow'
import { useMatchStore } from '../stores/match'

const props = defineProps<{ id: string }>()
const store = useMatchStore()
const router = useRouter()
const serverNow = useServerNow(toRef(store, 'clock'))

const spec = ref('')
const uploading = ref(false)
const uploadError = ref<string | null>(null)
const actionError = ref<string | null>(null)

const match = computed(() => store.snapshot)
// Tempo restante = prazo (do servidor) − "agora no servidor" (relógio monotônico; ver serverClock.ts).
const remaining = computed(() =>
  match.value?.round ? Math.max(0, Date.parse(match.value.round.endsAt) - serverNow.value) : 0)
const remainingLabel = computed(() => formatRemaining(remaining.value))
const urgent = computed(() => remaining.value > 0 && remaining.value < 60_000)
const abandonedMessage = computed(() => {
  const m = match.value
  if (m?.result === 'WIN') return `${m.opponent?.displayName} desistiu: você venceu por W.O.`
  if (m?.result === 'ABANDONED') return 'Você desistiu da partida.'
  if (!m?.currentRound) return 'A sala foi cancelada antes de começar.'
  return 'O adversário desistiu antes de você enviar uma submissão válida: partida anulada, sem efeito no rating.'
})
const canSubmit = computed(() => match.value?.state === 'ROUND_ACTIVE' && remaining.value > 0)

const rejectMessages: Record<string, string> = {
  SUBMISSION_LATE: 'O prazo da rodada já terminou.',
  SUBMISSION_LIMIT: 'Limite de 10 submissões nesta rodada.',
  ROUND_NOT_ACTIVE: 'A rodada não está aberta para submissões.',
  UPLOAD_TOO_LARGE: 'Arquivo grande demais.',
}

onMounted(() => store.connect(props.id))
onUnmounted(() => store.disconnect())

// Rodada nova → carrega o enunciado dela (o servidor só libera depois que a rodada começa).
watch(() => match.value?.currentRound, async (round) => {
  spec.value = ''
  if (round && match.value) {
    try {
      spec.value = renderMarkdown(await api.get<string>(`/api/matches/${match.value.id}/rounds/${round}/spec`))
    } catch {
      spec.value = '<p class="error">Não foi possível carregar o enunciado. Recarregue a página.</p>'
    }
  }
}, { immediate: true })

watch(() => match.value?.state, (state) => {
  if (state === 'FINISHED') {
    void router.push({ name: 'result', params: { id: props.id } })
  }
})

const starting = ref(false)

async function start() {
  actionError.value = null
  starting.value = true
  try {
    await store.start(props.id)
  } catch (e) {
    actionError.value = e instanceof ApiError ? e.message : 'Não foi possível iniciar.'
  } finally {
    starting.value = false
  }
}

async function abandon() {
  const current = match.value
  const question = current?.state === 'CREATED'
    ? 'Cancelar a sala? O convite deixa de valer.'
    : current?.mode === 'DUEL'
      ? 'Desistir do duelo? Se o adversário já enviou uma submissão válida, ele vence por W.O.'
      : 'Desistir da partida? As rodadas restantes valem 0.'
  if (!confirm(question)) {
    return
  }
  actionError.value = null
  try {
    await store.abandon(props.id)
  } catch (e) {
    actionError.value = e instanceof ApiError ? e.message : 'Não foi possível desistir.'
  }
}

async function upload(file: File) {
  uploading.value = true
  uploadError.value = null
  try {
    await store.submit(file)
  } catch (e) {
    uploadError.value = e instanceof ApiError ? (rejectMessages[e.code] ?? e.message) : 'Falha no envio.'
    await store.refreshSubmissions()
  } finally {
    uploading.value = false
  }
}
</script>

<template>
  <section v-if="!match" class="muted">Carregando partida…</section>

  <section v-else-if="match.state === 'CREATED'" class="panel stack" style="max-width: 640px; margin: 2rem auto">
    <h1>{{ match.kitTitle }}</h1>
    <ul class="muted">
      <li>{{ match.totalRounds }} rodadas cronometradas sobre o mesmo projeto. Baixe o starter no lobby antes de começar.</li>
      <li>No fim de cada rodada vale a <strong>última submissão</strong>, avaliada por testes ocultos.</li>
      <li>A avaliação é cumulativa: quebrar algo de uma rodada anterior custa pontos.</li>
      <li>O relógio é o do servidor. Fechar a aba não pausa nada.</li>
    </ul>
    <p v-if="actionError" class="error">{{ actionError }}</p>
    <DuelRoom v-if="match.mode === 'DUEL'" :match="match" :busy="starting" @ready="start" @cancel="abandon" />
    <button v-else class="primary" :disabled="starting" @click="start">Começar a rodada 1</button>
  </section>

  <section v-else-if="match.state === 'ABANDONED'" class="panel stack">
    <h1>{{ match.result === 'WIN' ? 'Vitória por W.O.' : 'Partida encerrada' }}</h1>
    <p class="muted">{{ abandonedMessage }}</p>
    <RouterLink to="/">Voltar ao lobby</RouterLink>
  </section>

  <section v-else class="stack">
    <header class="panel row" style="justify-content: space-between">
      <div>
        <span class="muted small">Rodada {{ match.currentRound }} de {{ match.totalRounds }}</span>
        <h2>{{ match.round?.title }}</h2>
      </div>
      <div class="timer" :class="{ urgent }" aria-live="polite">
        {{ match.state === 'ROUND_EVALUATING' ? 'Avaliando…' : remainingLabel }}
      </div>
      <div class="score">
        <span class="muted small">Você</span> <strong>{{ Number(match.myScore).toFixed(2) }}</strong>
        <template v-if="match.opponent">
          <span class="muted small"> × {{ match.opponent.displayName }}</span> <strong>{{ Number(match.opponent.score).toFixed(2) }}</strong>
          <div class="muted small">O placar do adversário atualiza ao fim de cada rodada.</div>
        </template>
      </div>
    </header>

    <p v-if="match.state === 'ROUND_EVALUATING'" class="notice">
      Prazo encerrado. Avaliando a última submissão da rodada {{ match.currentRound }}; a próxima começa em instantes.
    </p>
    <p v-if="!store.connected" class="muted small">Reconectando ao servidor…</p>

    <GhostBar v-if="match.ghost" :ghost="match.ghost" :rounds="match.rounds" :server-now="serverNow" :max-score="match.maxScore" />

    <div class="layout">
      <article class="panel markdown" v-html="spec"></article>
      <aside class="stack">
        <div class="panel stack">
          <h2>Submeter</h2>
          <UploadDropzone :disabled="!canSubmit || uploading" :busy="uploading" @file="upload" />
          <p v-if="uploadError" class="error" role="alert">{{ uploadError }}</p>
          <a class="small" :href="`/api/matches/${match.id}/rounds/${match.currentRound}/public-tests`"
             :download="`round-${match.currentRound}.jsonl`">Baixar testes públicos da rodada</a>
        </div>
        <div class="panel stack">
          <h2>Minhas submissões</h2>
          <SubmissionList :submissions="store.submissions" />
        </div>
        <p v-if="actionError" class="error" role="alert">{{ actionError }}</p>
        <button class="danger" @click="abandon">Desistir</button>
      </aside>
    </div>
  </section>
</template>

<style scoped>
.layout { display: grid; grid-template-columns: minmax(0, 1fr) 360px; gap: 1rem; align-items: start; }
@media (max-width: 900px) { .layout { grid-template-columns: 1fr; } }
.timer { font: 700 2rem/1 var(--mono); font-variant-numeric: tabular-nums; }
.timer.urgent { color: var(--bad); }
.score strong { font-size: 1.4rem; font-variant-numeric: tabular-nums; }
</style>
