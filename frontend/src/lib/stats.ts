import type { HistoryItem } from '../api/types'

/**
 * Números do painel, só a partir do histórico que a API devolve (as 100 partidas mais recentes).
 * Nada é estimado: sem dado, o valor é `null` e a tela mostra um traço.
 */
export interface Summary {
  played: number
  wins: number
  losses: number
  draws: number
  winRate: number | null
  average: number | null
  best: number | null
  streak: number
}

const ACTIVE = new Set(['CREATED', 'ROUND_ACTIVE', 'ROUND_EVALUATING'])

export const isActive = (item: HistoryItem) => ACTIVE.has(item.state)

/** Partidas com resultado, da mais nova para a mais antiga. Anuladas e canceladas não contam. */
export const decided = (items: HistoryItem[]) =>
  items.filter((item) => item.result !== null).sort((a, b) => Date.parse(b.createdAt) - Date.parse(a.createdAt))

export function summarize(items: HistoryItem[]): Summary {
  const games = decided(items)
  const count = (result: string) => games.filter((game) => game.result === result).length
  const scores = scoreSeries(items, Infinity).map((point) => point.score)
  const wins = count('WIN')
  const firstNonWin = games.findIndex((game) => game.result !== 'WIN')
  return {
    played: games.length,
    wins,
    losses: count('LOSS') + count('ABANDONED'),
    draws: count('DRAW'),
    winRate: games.length ? wins / games.length : null,
    average: scores.length ? scores.reduce((sum, score) => sum + score, 0) / scores.length : null,
    best: scores.length ? Math.max(...scores) : null,
    streak: firstNonWin === -1 ? games.length : firstNonWin,
  }
}

export interface ScorePoint { id: string; score: number; result: HistoryItem['result']; createdAt: string }

/** Pontuação das partidas terminadas, da mais antiga para a mais nova. */
export function scoreSeries(items: HistoryItem[], limit = 16): ScorePoint[] {
  const points = items
    .filter((item) => item.state === 'FINISHED' && item.finalScore !== null)
    .sort((a, b) => Date.parse(a.createdAt) - Date.parse(b.createdAt))
    .map(({ id, finalScore, result, createdAt }) => ({ id, score: Number(finalScore), result, createdAt }))
  return limit === Infinity ? points : points.slice(-limit)
}
