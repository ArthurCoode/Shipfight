import { defineStore } from 'pinia'
import { computed, ref, shallowRef } from 'vue'
import { api } from '../api/http'
import type { DailyInfo, HistoryItem, Kit, Rating } from '../api/types'
import { explain } from '../lib/labels'
import { createServerClock, type ServerClock } from '../lib/serverClock'
import { isActive, summarize } from '../lib/stats'

/** Por quanto tempo reaproveitar: a API aceita 30 requisições por minuto por usuário. */
const FRESH_MS = 15_000

/**
 * Dados do jogador, compartilhados por painel, jogar, partidas e rating. Cada parte carrega e
 * falha sozinha: um erro no rating não esconde o histórico.
 */
export const useArenaStore = defineStore('arena', () => {
  const kits = ref<Kit[] | null>(null)
  const history = ref<HistoryItem[] | null>(null)
  const ratings = ref<Rating[] | null>(null)
  const daily = shallowRef<DailyInfo | null>(null)
  /** Relógio do servidor para a contagem até os próximos desafios (monotônico; ver serverClock.ts). */
  const dailyClock = shallowRef<ServerClock | null>(null)
  const errors = ref<{ daily?: string; kits?: string; history?: string; ratings?: string }>({})
  const loadedAt = new Map<string, number>()

  async function load(part: 'daily' | 'kits' | 'history' | 'ratings', force = false) {
    const target = { daily, kits, history, ratings }[part]
    if (!force && target.value && performance.now() - (loadedAt.get(part) ?? -Infinity) < FRESH_MS) return
    const path = { daily: '/api/kits/daily', kits: '/api/kits', history: '/api/matches', ratings: '/api/me/ratings' }[part]
    try {
      target.value = (await api.get<unknown>(path)) as never
      if (daily.value && part === 'daily') dailyClock.value = createServerClock(daily.value.serverTime)
      loadedAt.set(part, performance.now())
      delete errors.value[part]
    } catch (error) {
      errors.value[part] = explain(error, 'Não foi possível carregar estes dados.')
    }
  }

  const loadAll = () => Promise.all([load('daily'), load('kits'), load('history'), load('ratings')])

  /** O histórico mudou (partida criada, cancelada ou terminada): a próxima leitura vai ao servidor. */
  function stale() {
    loadedAt.delete('history')
    loadedAt.delete('ratings')
  }

  /** Outro usuário no mesmo navegador não pode ver os dados do anterior. */
  function clear() {
    history.value = null
    ratings.value = null
    errors.value = {}
    stale()
  }

  const summary = computed(() => summarize(history.value ?? []))
  const active = computed(() => (history.value ?? []).filter(isActive))
  const hasRanked = computed(() => (kits.value ?? []).some((kit) => kit.ranked))

  return { daily, dailyClock, kits, history, ratings, errors, summary, active, hasRanked, load, loadAll, stale, clear }
})
