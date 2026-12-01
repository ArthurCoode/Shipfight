<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ApiError, api } from '../api/http'
import type { MatchResult } from '../api/types'
import FeedbackList from '../components/FeedbackList.vue'

const props = defineProps<{ id: string }>()
const result = ref<MatchResult | null>(null)
const error = ref<string | null>(null)
const open = ref<number | null>(null)

onMounted(async () => {
  try {
    result.value = await api.get<MatchResult>(`/api/matches/${props.id}/result`)
  } catch (e) {
    error.value = e instanceof ApiError && e.code === 'MATCH_NOT_FINISHED'
      ? 'A partida ainda não terminou.'
      : 'Não foi possível carregar o resultado.'
  }
})

const headline = computed(() => ({ WIN: 'Vitória!', LOSS: 'Derrota', DRAW: 'Empate', ABANDONED: 'Abandonada' } as Record<string, string>)[result.value?.result ?? ''] ?? 'Resultado')

const decidedBy: Record<string, string> = {
  FINAL_SCORE: 'pela pontuação final',
  LAST_ROUND_SCORE: 'no desempate pela pontuação da última rodada',
  SUBMISSION_TIME: 'no desempate pelo tempo de submissão',
  NONE: 'empate em todos os critérios',
}

function ghostRound(round: number) {
  return result.value?.ghost?.rounds.find((r) => r.round === round)
}

const rivalName = computed(() => result.value?.opponent?.displayName ?? 'Fantasma')

/** Testes do adversário (pessoa ou fantasma) na rodada. */
function rivalRound(round: number) {
  const opponent = result.value?.opponent?.rounds.find((r) => r.round === round)
  if (opponent) {
    return opponent.submissionSeconds === null ? 'sem submissão' : `${opponent.passed}/${opponent.total}`
  }
  const ghost = ghostRound(round)
  return ghost ? `${ghost.passed}/${ghost.total}` : '—'
}

function seconds(value: number | null) {
  if (value === null) return '—'
  return `${Math.floor(value / 60)}m${String(value % 60).padStart(2, '0')}s`
}
</script>

<template>
  <p v-if="error" class="error">{{ error }}</p>
  <section v-else-if="result" class="stack">
    <header class="panel row" style="justify-content: space-between">
      <div>
        <span class="muted small">{{ result.kitTitle }} · {{ result.tier }}</span>
        <h1>
          <span class="badge" :class="result.result ?? ''" style="font-size: 1rem">{{ headline }}</span>
        </h1>
        <span v-if="result.rating" class="small">
          Rating: {{ Number(result.rating.before).toFixed(0) }} → <strong>{{ Number(result.rating.after).toFixed(0) }}</strong>
        </span>
        <span v-else-if="result.mode === 'DUEL'" class="muted small">Duelo de treino: o rating não muda. </span>
        <span v-if="result.decidedBy" class="muted small">Decidido {{ decidedBy[result.decidedBy] }}.</span>
      </div>
      <div class="versus">
        <div><span class="muted small">Você</span><strong>{{ Number(result.finalScore).toFixed(2) }}</strong></div>
        <span class="muted">×</span>
        <div v-if="result.opponent">
          <span class="muted small">{{ result.opponent.displayName }}</span>
          <strong>{{ Number(result.opponent.finalScore).toFixed(2) }}</strong>
        </div>
        <div v-else-if="result.ghost">
          <span class="muted small">👻 {{ result.ghost.displayName }}</span>
          <strong class="ghost">{{ Number(result.ghost.finalScore).toFixed(2) }}</strong>
        </div>
      </div>
    </header>

    <div class="panel">
      <table>
        <thead>
          <tr><th>Rodada</th><th>Testes</th><th>Pontos</th><th>Tempo</th><th>{{ rivalName }}</th><th></th></tr>
        </thead>
        <tbody>
          <template v-for="round in result.rounds" :key="round.round">
            <tr>
              <td>{{ round.round }}. {{ round.title }}</td>
              <td>
                <span v-if="round.evaluation === 'NONE'" class="badge NONE">sem submissão</span>
                <span v-else-if="round.evaluation === 'RUNNER_ABORTED'" class="badge RUNNER_ABORTED">avaliação não concluída</span>
                <span v-else>{{ round.passed }}/{{ round.total }}</span>
              </td>
              <td>{{ Number(round.points).toFixed(2) }}</td>
              <td>{{ seconds(round.submissionSeconds) }}</td>
              <td :class="{ ghost: result.ghost }">{{ rivalRound(round.round) }}</td>
              <td>
                <button v-if="round.cases.length" class="small" @click="open = open === round.round ? null : round.round">
                  {{ open === round.round ? 'Ocultar casos' : 'Ver casos' }}
                </button>
              </td>
            </tr>
            <tr v-if="round.feedback.length">
              <td colspan="6"><FeedbackList :messages="round.feedback" /></td>
            </tr>
            <tr v-if="open === round.round">
              <td colspan="6">
                <!-- Nome do caso e status apenas: nunca o esperado (seção 11.5). -->
                <ul class="cases">
                  <li v-for="testCase in round.cases" :key="testCase.name">
                    <span class="badge" :class="testCase.status">{{ testCase.status }}</span>
                    <code class="small">{{ testCase.name }}</code>
                  </li>
                </ul>
              </td>
            </tr>
          </template>
        </tbody>
      </table>
      <p class="muted small">Pontuação máxima: {{ Number(result.maxScore).toFixed(2) }}. A rodada N avalia os testes ocultos das rodadas 1..N.</p>
    </div>

    <div class="row">
      <RouterLink class="button primary" to="/">Jogar de novo</RouterLink>
      <RouterLink class="button" to="/partidas">Histórico</RouterLink>
    </div>
  </section>
  <p v-else class="muted">Carregando…</p>
</template>

<style scoped>
.versus { display: flex; align-items: center; gap: 1.25rem; }
.versus div { display: flex; flex-direction: column; align-items: center; }
.versus strong { font-size: 1.8rem; font-variant-numeric: tabular-nums; }
.ghost { color: var(--ghost); }
.cases { list-style: none; margin: 0; padding: 0; columns: 2; }
.cases li { display: flex; gap: .5rem; align-items: center; padding: .15rem 0; break-inside: avoid; }
</style>
