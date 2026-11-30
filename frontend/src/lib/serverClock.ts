/**
 * Relógio do SERVIDOR no navegador (seção 14.3, ADR 0020).
 *
 * O servidor manda `serverTime` em cada snapshot. Guardamos esse instante junto com
 * `performance.now()` e, dali em diante, só somamos o tempo decorrido MONOTÔNICO:
 *
 *   agora no servidor = serverTime + (performance.now() - t0)
 *
 * `performance.now()` não muda quando o usuário altera o relógio do sistema; `Date.now()` muda.
 * Por isso `Date.now()` não aparece aqui: o cronômetro não depende do relógio do cliente.
 */
export interface ServerClock {
  /** Instante atual do servidor, em milissegundos desde a época. */
  now(): number
  /** Milissegundos que faltam até `isoInstant` (nunca negativo). */
  remaining(isoInstant: string): number
}

/** Fonte monotônica injetável, para os testes simularem a passagem do tempo. */
export type MonotonicSource = () => number

export function createServerClock(serverTimeIso: string, monotonic: MonotonicSource = () => performance.now()): ServerClock {
  const serverAtSync = Date.parse(serverTimeIso)
  const monotonicAtSync = monotonic()
  const now = () => serverAtSync + (monotonic() - monotonicAtSync)
  return {
    now,
    remaining: (isoInstant: string) => Math.max(0, Date.parse(isoInstant) - now()),
  }
}

/** 754_000 ms → "12:34". */
export function formatRemaining(ms: number): string {
  const totalSeconds = Math.ceil(ms / 1000)
  const minutes = Math.floor(totalSeconds / 60)
  const seconds = totalSeconds % 60
  return `${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`
}
