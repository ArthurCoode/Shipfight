import type { GhostEvent, RoundView } from '../api/types'

/**
 * O fantasma é só VISUAL (seção 12.3): o servidor manda a linha do tempo inteira no início, e o
 * cliente revela cada evento quando o relógio do servidor passa de
 * `início da rodada + atSeconds`. O placar final dele já é conhecido pelo servidor.
 */
export function revealedEvents(events: GhostEvent[], rounds: RoundView[], serverNowMs: number): GhostEvent[] {
  const startOf = new Map(rounds.map((round) => [round.number, Date.parse(round.startsAt)]))
  return events.filter((event) => {
    const start = startOf.get(event.round)
    return start !== undefined && start + event.atSeconds * 1000 <= serverNowMs
  })
}

/** Pontos do fantasma até agora: a última avaliação revelada de cada rodada. */
export function ghostScore(revealed: GhostEvent[]): number {
  const lastPerRound = new Map<number, GhostEvent>()
  for (const event of [...revealed].sort((a, b) => a.atSeconds - b.atSeconds)) {
    lastPerRound.set(event.round, event)
  }
  // Soma só para exibição; o placar oficial do fantasma vem do servidor no fim da partida.
  const total = [...lastPerRound.values()].reduce((sum, event) => sum + Number(event.score), 0)
  return Math.round(total * 100) / 100
}
