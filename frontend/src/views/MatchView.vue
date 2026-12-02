<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, toRef, watch } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '../api/http'
import DuelRoom from '../components/DuelRoom.vue'
import GhostBar from '../components/GhostBar.vue'
import PracticeResult from '../components/PracticeResult.vue'
import RepoSetup from '../components/RepoSetup.vue'
import SubmissionList from '../components/SubmissionList.vue'
import UploadDropzone from '../components/UploadDropzone.vue'
import VersusTrack, { type VersusState } from '../components/VersusTrack.vue'
import AppIcon from '../components/ui/AppIcon.vue'
import ConfirmDialog from '../components/ui/ConfirmDialog.vue'
import ErrorState from '../components/ui/ErrorState.vue'
import { explain, points, starterUrl, tierLabel } from '../lib/labels'
import { renderMarkdown } from '../lib/markdown'
import { looksLikeRepo, saveRepo, savedRepo } from '../lib/repo'
import { formatRemaining } from '../lib/serverClock'
import { useServerNow } from '../lib/useServerNow'
import { useArenaStore } from '../stores/arena'
import { useAuthStore } from '../stores/auth'
import { useMatchStore } from '../stores/match'

const props = defineProps<{ id: string }>()
const store = useMatchStore()
const arena = useArenaStore()
const auth = useAuthStore()
const router = useRouter()
const serverNow = useServerNow(toRef(store, 'clock'))

const spec = ref('')
const specError = ref<string | null>(null)
const uploading = ref(false)
const uploadError = ref<string | null>(null)
const actionError = ref<string | null>(null)
const loadError = ref<string | null>(null)
const starting = ref(false)
const asking = ref(false)
const leaving = ref(false)
// Testar (casos públicos, não vale ponto) ou Enviar (vale ponto). Começa em Testar: é o caminho seguro.
const mode = ref<'practice' | 'submit'>('practice')
const finishing = ref(false)
// De onde vem o código: o repositório (o padrão) ou um .zip.
const repoUrl = ref(savedRepo(props.id))
const editingRepo = ref(!repoUrl.value)
const source = ref<'repo' | 'zip'>('repo')
const hasRepo = computed(() => !!repoUrl.value)
const askingFinish = ref(false)

// Só vale o snapshot DESTA partida: o store pode ainda guardar o da anterior.
const match = computed(() => (store.snapshot?.id === props.id ? store.snapshot : null))
// Tempo restante = prazo (do servidor) − "agora no servidor" (relógio monotônico; ver serverClock.ts).
const remaining = computed(() =>
  match.value?.round ? Math.max(0, Date.parse(match.value.round.endsAt) - serverNow.value) : 0)
const remainingLabel = computed(() => formatRemaining(remaining.value))
const urgent = computed(() => remaining.value > 0 && remaining.value < 60_000)
const left = computed(() => {
  const round = match.value?.round
  return round ? Math.min(1, remaining.value / (Date.parse(round.endsAt) - Date.parse(round.startsAt))) : 0
})
const canSubmit = computed(() => match.value?.state === 'ROUND_ACTIVE' && remaining.value > 0 && !match.value.finishedRound)
const practices = computed(() => store.practices.length)
const attempts = computed(() => store.submissions.filter((s) => s.status !== 'LATE').length)

const abandonedMessage = computed(() => {
  const m = match.value
  if (m?.result === 'WIN') return `${m.opponent?.displayName} desistiu: você venceu por W.O.`
  if (m?.result === 'ABANDONED') return 'Você desistiu da partida.'
  if (!m?.currentRound) return 'A partida foi cancelada antes de começar.'
  return 'O adversário desistiu antes de você enviar uma submissão válida: partida anulada, sem efeito no rating.'
})

// O desenho do confronto segue o snapshot. Nenhum estado aqui vem de temporizador.
const versus = computed<VersusState>(() => {
  const m = match.value
  if (!m) return 'idle'
  if (m.mode === 'SOLO_GHOST') return m.ghost ? (starting.value ? 'ready' : 'found') : 'idle'
  if (!m.opponent) return 'searching'
  return m.ready && m.opponent.ready ? 'ready' : 'found'
})
const question = computed(() => {
  const m = match.value
  if (m?.state === 'CREATED') return m.mode === 'DUEL'
    ? { title: 'Cancelar a sala?', text: 'O convite deixa de valer.', confirm: 'Cancelar a sala' }
    : { title: 'Cancelar a partida?', text: 'Ela ainda não começou: nada é registrado no placar.', confirm: 'Cancelar partida' }
  return m?.mode === 'DUEL'
    ? { title: 'Desistir do duelo?', text: 'Se o adversário já enviou uma submissão válida, ele vence por W.O.', confirm: 'Desistir do duelo' }
    : { title: 'Desistir da partida?', text: 'As rodadas restantes valem 0.', confirm: 'Desistir da partida' }
})

let mounted = true // sair da tela durante o carregamento não pode abrir um SSE órfão

async function connect() {
  loadError.value = null
  try {
    await store.refresh(props.id) // um id errado vira mensagem, em vez de "carregando" para sempre
    if (mounted && match.value && match.value.state !== 'FINISHED' && match.value.state !== 'ABANDONED') store.connect(props.id)
  } catch (e) {
    loadError.value = explain(e, 'Não foi possível carregar a partida.')
  }
}
onMounted(connect)
onUnmounted(() => {
  mounted = false
  store.disconnect()
  arena.stale()
})

// Rodada nova → carrega o enunciado dela (o servidor só libera depois que a rodada começa).
async function loadSpec() {
  const m = match.value
  spec.value = ''
  specError.value = null
  if (!m?.currentRound || m.state === 'ABANDONED') return
  try {
    spec.value = renderMarkdown(await api.get<string>(`/api/matches/${m.id}/rounds/${m.currentRound}/spec`))
  } catch (e) {
    specError.value = explain(e, 'Não foi possível carregar o enunciado.')
  }
}
watch(() => match.value?.currentRound, loadSpec, { immediate: true })

watch(() => match.value?.state, (state) => {
  if (state === 'FINISHED') {
    void router.replace({ name: 'result', params: { id: props.id } })
  }
}, { immediate: true })

async function start() {
  actionError.value = null
  starting.value = true
  try {
    await store.start(props.id)
  } catch (e) {
    actionError.value = explain(e, 'Não foi possível iniciar.')
  } finally {
    starting.value = false
  }
}

async function abandon() {
  actionError.value = null
  leaving.value = true
  try {
    await store.abandon(props.id)
  } catch (e) {
    actionError.value = explain(e, 'Não foi possível desistir.')
  } finally {
    leaving.value = false
    asking.value = false
  }
}

async function upload(file: File) {
  uploading.value = true
  uploadError.value = null
  try {
    if (mode.value === 'practice') await store.practice(file)
    else await store.submit(file)
  } catch (e) {
    uploadError.value = explain(e, 'Falha no envio. Tente de novo.')
    await (mode.value === 'practice' ? store.refreshPractices() : store.refreshSubmissions()).catch(() => undefined)
  } finally {
    uploading.value = false
  }
}

async function sendRepo() {
  if (!looksLikeRepo(repoUrl.value)) {
    uploadError.value = 'Cole o link do repositório no GitHub ou no GitLab.'
    return
  }
  uploading.value = true
  uploadError.value = null
  try {
    await store.sendRepo(repoUrl.value.trim(), mode.value === 'practice')
    saveRepo(props.id, repoUrl.value.trim())
    editingRepo.value = false
  } catch (e) {
    uploadError.value = explain(e, 'Falha no envio. Tente de novo.')
    await (mode.value === 'practice' ? store.refreshPractices() : store.refreshSubmissions()).catch(() => undefined)
  } finally {
    uploading.value = false
  }
}

async function finish() {
  const m = match.value
  if (!m?.currentRound) return
  actionError.value = null
  finishing.value = true
  try {
    await store.finishRound(m.id, m.currentRound)
  } catch (e) {
    actionError.value = explain(e, 'Não foi possível concluir a rodada.')
  } finally {
    finishing.value = false
    askingFinish.value = false
  }
}
const finishQuestion = computed(() => ({
  title: `Concluir a rodada ${match.value?.currentRound ?? ''}?`,
  text: match.value?.mode === 'DUEL'
    ? 'Você não poderá enviar mais nada nesta rodada. Ela fecha quando o adversário também concluir, ou no prazo.'
    : 'Você não poderá enviar mais nada nesta rodada. Vale o último envio, e a rodada fecha agora.',
  confirm: 'Concluir rodada',
}))
</script>

<template>
  <div>
    <ErrorState v-if="loadError" :text="loadError" @retry="connect" />
    <div v-else-if="!match" class="skeleton" style="height: 70vh" aria-label="Carregando partida" />

    <section v-else-if="match.state === 'CREATED'" class="lobby">
      <header>
        <h1>{{ match.mode === 'DUEL' ? (match.opponent ? 'Adversário na sala' : 'Procurando adversário') : match.ghost ? 'Fantasma escolhido' : 'Pronto para começar' }}</h1>
        <p class="muted">{{ match.kitTitle }} · {{ match.language.label }} · {{ tierLabel[match.tier] }} · {{ match.totalRounds }} rodadas</p>
      </header>
      <div class="panel arena">
        <VersusTrack :state="versus" :me="auth.user?.displayName ?? ''" :rival="match.opponent?.displayName ?? match.ghost?.displayName ?? null"
                     :me-ready="match.ready" :rival-ready="match.opponent?.ready" />
        <DuelRoom v-if="match.mode === 'DUEL'" :match="match" :busy="starting || leaving" @ready="start" @cancel="asking = true" />
        <div v-else class="solo">
          <p class="muted">{{ match.ghost ? (match.ghost.synthetic ? 'Gerado da solução de referência, com tempos simulados.' : 'Gravação de uma partida real, reproduzida no mesmo ritmo.') : 'Sem fantasma disponível para esta faixa: você joga contra o relógio.' }}</p>
          <div class="row" style="justify-content: center">
            <button class="btn primary lg" type="button" :disabled="starting" @click="start">{{ starting ? 'Iniciando…' : 'Começar a rodada 1' }}</button>
            <button class="btn danger lg" type="button" :disabled="starting" @click="asking = true">Cancelar</button>
          </div>
          <p v-if="!hasRepo" class="muted small">Antes de começar, <a class="link" href="#repositorio">prepare seu repositório</a>: o relógio corre a partir do clique.</p>
        </div>
        <p v-if="actionError" class="alert bad" role="alert"><AppIcon name="alert" /> {{ actionError }}</p>
        <p v-if="!store.connected" class="muted small offline" role="status"><AppIcon name="spinner" class="spin" :size="15" /> Conectando ao servidor…</p>
      </div>
      <RepoSetup :match="match" @verified="(url) => { repoUrl = url; editingRepo = false }" />
      <div class="prep">
        <h2>Durante a partida</h2>
        <ol>
          <li><strong>Leia o enunciado</strong> quando a rodada abrir, implemente no seu editor e faça commit e push.</li>
          <li><strong>Teste, depois envie.</strong> "Testar" roda os testes públicos e mostra o que seu programa respondeu, sem gastar envio. "Enviar" vale ponto: conta o último envio, avaliado por testes ocultos.</li>
          <li><strong>A próxima rodada abre sozinha</strong> e continua sobre o mesmo código. Quebrar algo anterior custa pontos.</li>
        </ol>
      </div>
    </section>

    <section v-else-if="match.state === 'ABANDONED'" class="ended panel">
      <h1>{{ match.result === 'WIN' ? 'Vitória por W.O.' : 'Partida encerrada' }}</h1>
      <p class="muted">{{ abandonedMessage }}</p>
      <div class="row"><RouterLink class="btn primary" :to="{ name: 'play' }">Encontrar partida</RouterLink><RouterLink class="btn" :to="{ name: 'dashboard' }">Ir para o painel</RouterLink></div>
    </section>

    <section v-else class="play">
      <h1 v-if="!spec" class="sr-only">Rodada {{ match.currentRound }}</h1>
      <header class="hud">
        <div class="title">
          <ol class="steps" :aria-label="`Rodada ${match.currentRound} de ${match.totalRounds}`"><li v-for="n in match.totalRounds" :key="n" :class="{ done: n < (match.currentRound ?? 0), now: n === match.currentRound }" /></ol>
          <span class="muted small">Rodada {{ match.currentRound }} de {{ match.totalRounds }} · {{ match.language.label }}</span>
          <p class="name">{{ match.round?.title }}</p>
        </div>
        <div class="clock num" :class="{ urgent, idle: match.state === 'ROUND_EVALUATING' }" role="timer" :aria-label="match.state === 'ROUND_EVALUATING' ? 'Avaliando' : `Restam ${remainingLabel}`">
          {{ match.state === 'ROUND_EVALUATING' ? 'Avaliando' : remainingLabel }}
        </div>
        <div class="score">
          <div><small>Você</small><strong class="num">{{ points(match.myScore) }}</strong></div>
          <div v-if="match.opponent" class="them"><small>{{ match.opponent.displayName }}</small><strong class="num">{{ points(match.opponent.score) }}</strong></div>
        </div>
        <i class="time" :class="{ urgent }" :style="{ transform: `scaleX(${left})` }" aria-hidden="true" />
      </header>

      <p v-if="match.state === 'ROUND_EVALUATING'" class="alert warn" role="status"><AppIcon name="spinner" class="spin" />
        <span>Prazo encerrado. Avaliando o último envio da rodada {{ match.currentRound }}. {{ match.currentRound === match.totalRounds ? 'O resultado sai em instantes.' : 'A próxima começa em instantes.' }}</span></p>
      <p v-if="!store.connected" class="alert warn" role="status"><AppIcon name="spinner" class="spin" /> Reconectando ao servidor. O relógio continua valendo.</p>
      <p v-if="match.finishedRound && match.state === 'ROUND_ACTIVE'" class="alert ok" role="status"><AppIcon name="check" />
        <span>Você concluiu a rodada {{ match.currentRound }}. {{ match.opponent && !match.opponent.finishedRound ? `Ela fecha quando ${match.opponent.displayName} concluir, ou no prazo.` : 'Fechando…' }}</span></p>
      <p v-else-if="match.opponent?.finishedRound && match.state === 'ROUND_ACTIVE'" class="muted small" role="status">{{ match.opponent.displayName }} concluiu esta rodada. Você tem até o prazo.</p>
      <p v-if="match.opponent" class="muted small">O placar do adversário atualiza ao fim de cada rodada.</p>
      <GhostBar v-if="match.ghost" :ghost="match.ghost" :rounds="match.rounds" :server-now="serverNow" :max-score="match.maxScore" :my-score="match.myScore" />

      <div class="layout">
        <article class="panel">
          <ErrorState v-if="specError" :text="specError" @retry="loadSpec" />
          <div v-else-if="!spec" class="skeleton" style="height: 320px" />
          <!-- eslint-disable-next-line vue/no-v-html: sanitizado em renderMarkdown -->
          <div v-else class="markdown" v-html="spec" />
        </article>
        <aside class="stack">
          <div class="panel stack">
            <div class="modes" role="radiogroup" aria-label="O que fazer com o .zip">
              <label class="mode-opt"><input v-model="mode" type="radio" value="practice" /><span><strong>Testar</strong><small>Testes públicos · não vale ponto</small></span></label>
              <label class="mode-opt"><input v-model="mode" type="radio" value="submit" /><span><strong>Enviar</strong><small>Testes ocultos · vale ponto</small></span></label>
            </div>
            <div class="sources" role="tablist" aria-label="De onde vem o código">
              <button type="button" role="tab" :aria-selected="source === 'repo'" :class="{ on: source === 'repo' }" @click="source = 'repo'">Repositório</button>
              <button type="button" role="tab" :aria-selected="source === 'zip'" :class="{ on: source === 'zip' }" @click="source = 'zip'">Arquivo .zip</button>
            </div>
            <form v-if="source === 'repo'" class="repo-send" @submit.prevent="sendRepo">
              <div v-if="!editingRepo && repoUrl" class="repo-line">
                <code :title="repoUrl">{{ repoUrl.replace('https://', '') }}</code>
                <button class="btn quiet sm" type="button" @click="editingRepo = true">Trocar</button>
              </div>
              <template v-else>
                <label class="sr-only" for="repo-link">Link do repositório</label>
                <input id="repo-link" v-model="repoUrl" class="input" type="text" inputmode="url" spellcheck="false" autocomplete="off"
                       placeholder="https://github.com/seu-usuario/repositorio" required />
              </template>
              <button class="btn primary block" type="submit" :disabled="!canSubmit || uploading || (mode === 'submit' ? attempts >= 10 : practices >= 20)">
                <AppIcon :name="uploading ? 'spinner' : mode === 'practice' ? 'play' : 'upload'" :class="{ spin: uploading }" :size="17" />
                {{ uploading ? 'Buscando o último commit…' : mode === 'practice' ? 'Testar o último commit' : 'Enviar o último commit' }}
              </button>
            </form>
            <UploadDropzone v-else :action="mode === 'practice' ? 'Testar' : 'Enviar'" :busy="uploading"
                            :disabled="!canSubmit || uploading || (mode === 'submit' ? attempts >= 10 : practices >= 20)" @file="upload" />
            <p v-if="uploadError" class="alert bad" role="alert"><AppIcon name="alert" /> {{ uploadError }}</p>
            <p class="muted small">
              <template v-if="mode === 'practice'">Roda os testes públicos desta rodada e das anteriores e mostra o que seu programa respondeu. Não gasta envio.</template>
              <template v-else>Vale o último envio da rodada, avaliado por testes ocultos. <span class="num">{{ attempts }} de 10</span> envios usados.</template>
              <template v-if="source === 'repo'">{{ ' ' }}Faça push antes: vale o commit que estiver no ramo principal na hora do clique, com o <code>{{ match.language.mainFile }}</code> na raiz.</template>
              <template v-else>{{ ' ' }}Compacte com o <code>{{ match.language.mainFile }}</code> na raiz. Só são aceitos arquivos {{ match.language.extensions.join(', ') }}.</template>
            </p>
            <div class="files">
              <a class="link small" :href="starterUrl(match.kitId, match.language.id)" download>Baixar starter</a>
              <a class="link small" :href="`/api/matches/${match.id}/rounds/${match.currentRound}/public-tests`" :download="`round-${match.currentRound}.jsonl`">Testes públicos da rodada</a>
            </div>
          </div>
          <div v-if="store.practices.length" class="panel"><div class="panel-head"><h2>Último teste</h2><span class="small muted num">{{ practices }} de 20</span></div>
            <PracticeResult :practice="store.practices[0]" /></div>
          <div class="panel"><div class="panel-head"><h2>Seus envios</h2></div><SubmissionList :submissions="store.submissions" /></div>
          <p v-if="actionError" class="alert bad" role="alert"><AppIcon name="alert" /> {{ actionError }}</p>
          <div class="row">
            <button v-if="match.state === 'ROUND_ACTIVE' && !match.finishedRound" class="btn" type="button" :disabled="finishing || attempts === 0"
                    :title="attempts === 0 ? 'Envie uma solução antes de concluir' : undefined" @click="askingFinish = true"><AppIcon name="check" /> Concluir rodada</button>
            <button class="btn danger" type="button" @click="asking = true"><AppIcon name="flag" /> Desistir</button>
          </div>
        </aside>
      </div>
    </section>

    <ConfirmDialog :open="asking" v-bind="question" :busy="leaving" @close="asking = false" @confirm="abandon" />
    <ConfirmDialog :open="askingFinish" v-bind="finishQuestion" :busy="finishing" tone="primary" @close="askingFinish = false" @confirm="finish" />
  </div>
</template>

<style scoped>
.lobby { max-width: 920px; margin-inline: auto; display: grid; gap: 1.75rem; }
.lobby header { text-align: center; } .lobby header p { margin-top: .4rem; }
.arena { display: grid; gap: 2rem; padding: clamp(1.5rem, 5vw, 3.25rem); }
.solo { display: grid; gap: 1.25rem; text-align: center; }
.offline { display: flex; gap: .5rem; align-items: center; justify-content: center; }
.prep ol { margin-top: .9rem; counter-reset: s; display: grid; grid-template-columns: 1fr 1fr; gap: 0 2rem; }
.prep li { counter-increment: s; position: relative; padding: .9rem 0 .9rem 2.2rem; border-top: 1px solid var(--line); color: var(--silver-2); }
.prep li::before { content: counter(s); position: absolute; left: 0; font: 600 1rem var(--mono); color: var(--ember); }
.prep strong { color: var(--white); font-weight: 600; }
.ended { max-width: 640px; margin: 6vh auto 0; display: grid; gap: 1rem; padding: clamp(1.5rem, 5vw, 3rem); }
.play { display: grid; gap: 1rem; }
.hud { position: sticky; top: 0; z-index: 10; display: grid; grid-template-columns: 1fr auto 1fr; align-items: center; gap: 1rem 2rem; padding: 1rem 0 1.1rem; background: var(--night); border-bottom: 1px solid var(--line-2); }
.hud .name { font: 700 1.35rem/1.2 var(--display); letter-spacing: -.02em; color: var(--white); }
.steps { display: flex; gap: 4px; margin-bottom: .4rem; }
.steps li { width: 30px; height: 5px; background: var(--raised); transform: skewX(-20deg); }
.steps li.done { background: var(--silver-2); } .steps li.now { background: var(--ember); }
.clock { font-size: clamp(2.1rem, 5vw, 3.25rem); font-weight: 600; line-height: 1; color: var(--white); }
.clock.idle { font: 700 1.5rem var(--display); color: var(--silver-2); }
.clock.urgent { color: var(--ember); }
.score { display: flex; justify-content: flex-end; gap: 1.5rem; text-align: right; }
.score small { display: block; max-width: 14ch; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; color: var(--silver-2); font-size: .84rem; }
.score strong { font-size: 1.5rem; font-weight: 600; color: var(--white); }
.them strong { color: var(--silver); }
.time { position: absolute; left: 0; right: 0; bottom: -1px; height: 2px; background: var(--silver-2); transform-origin: left; transition: transform 250ms linear; }
.time.urgent { background: var(--ember); }
.layout { display: grid; grid-template-columns: minmax(0, 1fr) minmax(320px, 390px); gap: 1rem; align-items: start; margin-top: .5rem; }
.sources { display: flex; gap: 1.25rem; border-bottom: 1px solid var(--line); }
.sources button { padding: .35rem 0 .6rem; font: 500 .875rem var(--body); color: var(--silver-2); background: none; border: 0; border-bottom: 2px solid transparent; margin-bottom: -1px; cursor: pointer; }
.sources button:hover { color: var(--white); }
.sources button.on { color: var(--white); border-bottom-color: var(--ember); }
.sources button:focus-visible { outline: 2px solid var(--ember); outline-offset: 2px; }
.repo-send { display: grid; gap: .6rem; }
.repo-line { display: flex; align-items: center; justify-content: space-between; gap: .5rem; min-width: 0; padding: .55rem .75rem; background: var(--night); border: 1px solid var(--line); border-radius: var(--r); }
.repo-line code { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: .8125rem; color: var(--silver); }
.modes { display: grid; grid-template-columns: 1fr 1fr; gap: .5rem; }
.mode-opt { position: relative; cursor: pointer; }
.mode-opt input { position: absolute; opacity: 0; inset: 0; margin: 0; cursor: pointer; }
.mode-opt span { display: grid; gap: .1rem; padding: .6rem .8rem; border: 1px solid var(--line-2); border-radius: var(--r); transition: border-color var(--fast), background var(--fast); }
.mode-opt small { font-size: .78rem; color: var(--silver-2); }
.mode-opt:hover span { border-color: var(--silver-2); }
.mode-opt input:checked + span { border-color: var(--ember); background: #ff7a1a12; }
.mode-opt input:focus-visible + span { outline: 2px solid var(--ember); outline-offset: 3px; }
.files { display: flex; flex-wrap: wrap; gap: .5rem 1.5rem; }
.files a { padding-block: .3rem; }
@media (max-width: 1000px) { .layout { grid-template-columns: minmax(0, 1fr); } }
@media (max-width: 640px) {
  .prep ol { grid-template-columns: 1fr; }
  .hud { grid-template-columns: 1fr auto; gap: .5rem 1rem; }
  .score { grid-column: 1 / -1; justify-content: space-between; text-align: left; } .them { text-align: right; }
  .solo .btn { width: 100%; }
}
</style>
