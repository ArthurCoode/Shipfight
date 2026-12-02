import { describe, expect, it } from 'vitest'
import { ApiError } from '../api/http'
import type { HistoryItem } from '../api/types'
import { explain, outcome } from './labels'
import { isActive, scoreSeries, summarize } from './stats'

let clock = 0
const item = (over: Partial<HistoryItem>): HistoryItem => ({
  id: String(++clock), kitId: 'k', kitTitle: 'K', tier: 'JUNIOR', state: 'FINISHED', mode: 'SOLO_GHOST', opponent: null, language: 'Python',
  createdAt: new Date(clock * 1000).toISOString(), finalScore: 100, result: 'WIN', ...over,
})

describe('summarize', () => {
  it('sem partidas, não inventa números', () => {
    expect(summarize([])).toEqual({ played: 0, wins: 0, losses: 0, draws: 0, winRate: null, average: null, best: null, streak: 0 })
  })

  it('conta resultados; desistência é derrota e anulada ou em andamento não conta', () => {
    const s = summarize([
      item({ result: 'LOSS', finalScore: 50 }), item({ result: 'DRAW' }),
      item({ result: 'ABANDONED', state: 'ABANDONED', finalScore: null }),
      item({ result: null, state: 'ABANDONED', finalScore: null }),
      item({ result: null, state: 'ROUND_ACTIVE', finalScore: null }),
      item({ result: 'WIN', finalScore: 350 }),
    ])
    expect(s).toMatchObject({ played: 4, wins: 1, losses: 2, draws: 1, winRate: .25, best: 350, streak: 1 })
    expect(s.average).toBeCloseTo(500 / 3)
  })

  it('sequência conta as vitórias mais recentes, em qualquer ordem de chegada', () => {
    const games = [item({ result: 'WIN' }), item({ result: 'LOSS' }), item({ result: 'WIN' }), item({ result: 'WIN' })]
    expect(summarize([...games].reverse()).streak).toBe(2)
    expect(summarize(games).streak).toBe(2)
  })

  it('série de pontos: só terminadas, em ordem, com limite', () => {
    const series = scoreSeries([item({ finalScore: 3 }), item({ finalScore: 1 }), item({ finalScore: null, state: 'ABANDONED' })], 1)
    expect(series.map((p) => p.score)).toEqual([1])
    expect(isActive(item({ state: 'CREATED' }))).toBe(true)
    expect(isActive(item({}))).toBe(false)
  })
})

describe('textos', () => {
  it('traduz códigos da API e esconde detalhe de erro 500', () => {
    expect(explain(new ApiError(409, 'DUEL_FULL', 'x'))).toBe('Este duelo já tem dois jogadores.')
    expect(explain(new ApiError(422, 'SUBMISSION_REJECTED', 'MISSING_MAIN: detalhe'))).toBe('Envio recusado: falta o arquivo principal na raiz.')
    expect(explain(new ApiError(500, 'HTTP_500', 'NullPointer'))).not.toContain('NullPointer')
    expect(explain(new TypeError('rede'))).toContain('servidor')
  })

  it('W.O. é distinto de vitória e anulada não vira derrota', () => {
    expect(outcome(item({ state: 'ABANDONED', result: 'WIN' })).text).toBe('Vitória por W.O.')
    expect(outcome(item({ state: 'ABANDONED', result: null })).tone).toBe('mute')
  })
})
