import { describe, expect, it } from 'vitest'
import type { GhostEvent, RoundView } from '../api/types'
import { ghostScore, revealedEvents } from './ghost'

const rounds: RoundView[] = [
  { number: 1, title: 'Validação', startsAt: '2026-11-29T18:00:00Z', endsAt: '2026-11-29T18:15:00Z' },
  { number: 2, title: 'Filtro', startsAt: '2026-11-29T18:15:10Z', endsAt: '2026-11-29T18:30:10Z' },
]
const events: GhostEvent[] = [
  { round: 1, atSeconds: 120, passed: 4, total: 6, score: 66.67 },
  { round: 1, atSeconds: 600, passed: 6, total: 6, score: 100 },
  { round: 2, atSeconds: 300, passed: 14, total: 14, score: 100 },
  { round: 3, atSeconds: 60, passed: 26, total: 26, score: 150 },
]
const at = (iso: string) => Date.parse(iso)

describe('revealedEvents', () => {
  it('revela cada evento só quando o relógio do servidor chega nele', () => {
    expect(revealedEvents(events, rounds, at('2026-11-29T18:01:59Z'))).toHaveLength(0)
    expect(revealedEvents(events, rounds, at('2026-11-29T18:02:00Z'))).toHaveLength(1)
    expect(revealedEvents(events, rounds, at('2026-11-29T18:20:10Z'))).toHaveLength(3)
  })

  it('não revela eventos de rodadas que ainda não começaram', () => {
    const all = revealedEvents(events, rounds, at('2027-01-01T00:00:00Z'))
    expect(all.map((e) => e.round)).not.toContain(3)
  })
})

describe('ghostScore', () => {
  it('soma a última avaliação revelada de cada rodada', () => {
    expect(ghostScore(revealedEvents(events, rounds, at('2026-11-29T18:05:00Z')))).toBe(66.67)
    expect(ghostScore(revealedEvents(events, rounds, at('2026-11-29T18:20:10Z')))).toBe(200)
  })
})
