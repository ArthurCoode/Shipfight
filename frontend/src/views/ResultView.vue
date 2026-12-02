<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { api } from '../api/http'
import type { MatchResult } from '../api/types'
import CaseList from '../components/CaseList.vue'
import FeedbackList from '../components/FeedbackList.vue'
import AppIcon from '../components/ui/AppIcon.vue'
import ErrorState from '../components/ui/ErrorState.vue'
import { duration, explain, points, tierLabel } from '../lib/labels'
import { useArenaStore } from '../stores/arena'

const props = defineProps<{ id: string }>()
const arena = useArenaStore()
const result = ref<MatchResult | null>(null)
const error = ref<string | null>(null)
const open = ref<number | null>(null)

async function load() {
  error.value = null
  try {
    result.value = await api.get<MatchResult>(`/api/matches/${props.id}/result`)
    arena.stale()
    void arena.load('history') // atualiza o contador de partidas abertas do menu
  } catch (e) {
    error.value = explain(e, 'Não foi possível carregar o resultado.')
  }
}
onMounted(load)

const headline = computed(() => ({ WIN: 'Vitória', LOSS: 'Derrota', DRAW: 'Empate' } as Record<string, string>)[result.value?.result ?? ''] ?? 'Resultado')
const decidedBy: Record<string, string> = {
  FINAL_SCORE: 'Decidido pela pontuação final.',
  LAST_ROUND_SCORE: 'Desempate pela pontuação da última rodada.',
  SUBMISSION_TIME: 'Desempate pelo tempo de envio.',
  NONE: 'Empate em todos os critérios.',
}
const rival = computed(() => result.value?.opponent ?? result.value?.ghost ?? null)
const width = (value: number) => `${Math.min(100, (Number(value) / Number(result.value?.maxScore || 1)) * 100)}%`

/** Testes do adversário (pessoa ou fantasma) na rodada. Fantasma sem envio não tem linha. */
function rivalRound(round: number) {
  const opponent = result.value?.opponent?.rounds.find((r) => r.round === round)
  if (opponent) return opponent.submissionSeconds === null ? null : opponent
  return result.value?.ghost?.rounds.find((r) => r.round === round) ?? null
}
const change = computed(() => (result.value?.rating ? Math.round(result.value.rating.after) - Math.round(result.value.rating.before) : 0))
</script>

<template>
  <div>
    <ErrorState v-if="error" :text="error" @retry="load" />
    <div v-else-if="!result" class="skeleton" style="height: 70vh" />
    <template v-else>
      <header class="top" :class="result.result ?? ''">
        <div>
          <p class="muted">{{ result.kitTitle }} · {{ result.language }} · {{ tierLabel[result.tier] }}</p>
          <h1>{{ headline }}</h1>
          <p v-if="result.decidedBy" class="muted">{{ decidedBy[result.decidedBy] }}</p>
          <p v-if="result.rating" class="delta">Rating <span class="num">{{ Math.round(result.rating.before) }} → {{ Math.round(result.rating.after) }}</span> <span class="tag num" :class="change >= 0 ? 'ok' : 'bad'">{{ change >= 0 ? '+' : '' }}{{ change }}</span></p>
          <p v-else-if="result.mode === 'DUEL'" class="muted small">Duelo de treino: o rating não muda.</p>
        </div>
        <div class="totals">
          <div class="me"><span>Você</span><div class="bar"><i :style="{ width: width(result.finalScore) }" /></div><strong class="num">{{ points(result.finalScore) }}</strong></div>
          <div v-if="rival"><span>{{ rival.displayName }}</span><div class="bar"><i :style="{ width: width(rival.finalScore) }" /></div><strong class="num">{{ points(rival.finalScore) }}</strong></div>
          <p class="muted small">Máximo de {{ points(result.maxScore) }} pontos.</p>
        </div>
      </header>

      <section v-for="round in result.rounds" :key="round.round" class="round" :aria-labelledby="`r${round.round}`">
        <div class="head">
          <span class="n num">{{ round.round }}</span>
          <h2 :id="`r${round.round}`">{{ round.title }}</h2>
          <strong class="num">{{ points(round.points) }}</strong>
        </div>
        <dl>
          <div><dt>Você</dt><dd>
            <span v-if="round.evaluation === 'NONE'" class="muted">sem envio</span>
            <span v-else-if="round.evaluation === 'RUNNER_ABORTED'" class="bad">avaliação não concluída</span>
            <span v-else class="num">{{ round.passed }}/{{ round.total }}</span></dd></div>
          <div><dt>{{ rival?.displayName ?? 'Adversário' }}</dt><dd><span v-if="rivalRound(round.round)" class="num">{{ rivalRound(round.round)!.passed }}/{{ rivalRound(round.round)!.total }}</span><span v-else class="muted">sem envio</span></dd></div>
          <div><dt>Seu tempo</dt><dd class="num">{{ duration(round.submissionSeconds) }}</dd></div>
        </dl>
        <FeedbackList :messages="round.feedback" />
        <template v-if="round.cases.length">
          <button class="btn sm" type="button" :aria-expanded="open === round.round" :aria-controls="`c${round.round}`" @click="open = open === round.round ? null : round.round">
            {{ open === round.round ? 'Ocultar casos' : `Ver ${round.cases.length} casos` }}
          </button>
          <div v-if="open === round.round" :id="`c${round.round}`" class="cases"><CaseList :cases="round.cases" /></div>
        </template>
      </section>

      <div class="row" style="margin-top: 2rem">
        <RouterLink class="btn primary lg" :to="{ name: 'play' }">Jogar de novo <AppIcon name="arrow" class="go" /></RouterLink>
        <RouterLink class="btn lg" :to="{ name: 'history' }">Ver partidas</RouterLink>
      </div>
    </template>
  </div>
</template>

<style scoped>
.top { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1.2fr); gap: 2rem 3rem; align-items: end; padding-bottom: 2.25rem; border-bottom: 1px solid var(--line-2); }
.top h1 { font-size: clamp(3rem, 8vw, 5.5rem); font-weight: 800; letter-spacing: -.05em; line-height: 1; margin: .35rem 0 .6rem; animation: rise .4s var(--ease); }
.WIN h1 { color: var(--ember); }
.delta { margin-top: .6rem; color: var(--white); }
.totals { display: grid; gap: .9rem; }
.totals > div { display: grid; grid-template-columns: minmax(80px, 150px) 1fr 84px; gap: 1rem; align-items: center; }
.totals span { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.totals strong { text-align: right; font-size: 1.25rem; color: var(--white); font-weight: 600; }
.bar { height: 14px; background: var(--raised); transform: skewX(-20deg); overflow: hidden; }
.bar i { display: block; height: 100%; background: var(--silver-2); transform-origin: left; animation: fill .8s var(--ease); }
.me .bar i { background: var(--ember); }
@keyframes fill { from { transform: scaleX(0); } }
.round { display: grid; gap: 1rem; justify-items: start; padding: 1.75rem 0; border-bottom: 1px solid var(--line); }
.round > * { max-width: 100%; }
.head { width: 100%; display: grid; grid-template-columns: 2rem 1fr auto; align-items: baseline; }
.n { color: var(--ember); font-size: 1.1rem; }
.head h2 { font-size: 1.35rem; }
.head strong { font-size: 1.5rem; color: var(--white); font-weight: 600; }
.round > *:not(.head) { margin-left: 2rem; }
dl { display: flex; flex-wrap: wrap; gap: .75rem 3rem; }
dt { font-size: .84rem; color: var(--silver-2); } dd { color: var(--white); font-size: 1.0625rem; }
.bad { color: var(--bad); }
.cases { width: min(680px, calc(100% - 2rem)); }
@media (max-width: 800px) { .top { grid-template-columns: minmax(0, 1fr); } }
@media (max-width: 560px) { .round > *:not(.head) { margin-left: 0; } .cases { width: 100%; } .totals > div { grid-template-columns: 1fr auto; gap: .35rem 1rem; } .bar { grid-column: 1 / -1; grid-row: 2; } .row .btn { width: 100%; } }
</style>
