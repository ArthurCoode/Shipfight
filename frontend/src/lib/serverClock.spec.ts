import { afterEach, describe, expect, it, vi } from 'vitest'
import { createServerClock, formatRemaining } from './serverClock'

describe('createServerClock', () => {
  afterEach(() => vi.useRealTimers())

  it('conta o tempo a partir do serverTime com o relógio monotônico', () => {
    let monotonic = 1_000
    const clock = createServerClock('2026-11-29T18:00:00Z', () => monotonic)

    expect(clock.now()).toBe(Date.parse('2026-11-29T18:00:00Z'))
    monotonic += 61_500
    expect(clock.remaining('2026-11-29T18:15:00Z')).toBe(15 * 60_000 - 61_500)
  })

  /** Critério de aceite da Etapa 4: o cronômetro não depende do relógio do cliente. */
  it('não muda quando o usuário altera o relógio do sistema', () => {
    vi.useFakeTimers()
    vi.setSystemTime(new Date('2026-11-29T18:00:00Z'))
    let monotonic = 0
    const clock = createServerClock('2026-11-29T18:00:00Z', () => monotonic)
    const before = clock.remaining('2026-11-29T18:15:00Z')

    vi.setSystemTime(new Date('2026-11-29T19:30:00Z')) // alguém adiantou o relógio do Windows em 1h30
    expect(clock.remaining('2026-11-29T18:15:00Z')).toBe(before)

    vi.setSystemTime(new Date('2020-01-01T00:00:00Z')) // ...ou atrasou anos
    monotonic += 10_000
    expect(clock.remaining('2026-11-29T18:15:00Z')).toBe(before - 10_000)
  })

  it('o relógio do cliente adiantado ou atrasado em relação ao servidor não importa', () => {
    vi.useFakeTimers()
    vi.setSystemTime(new Date('2026-11-29T21:47:00Z')) // cliente 3h47 adiantado
    const clock = createServerClock('2026-11-29T18:00:00Z', () => 0)
    expect(clock.remaining('2026-11-29T18:15:00Z')).toBe(15 * 60_000)
  })

  it('nunca devolve tempo negativo', () => {
    const clock = createServerClock('2026-11-29T18:20:00Z', () => 0)
    expect(clock.remaining('2026-11-29T18:15:00Z')).toBe(0)
  })
})

describe('formatRemaining', () => {
  it.each([
    [900_000, '15:00'],
    [754_000, '12:34'],
    [59_001, '01:00'],
    [999, '00:01'],
    [0, '00:00'],
  ])('%i ms → %s', (ms, label) => {
    expect(formatRemaining(ms)).toBe(label)
  })
})
