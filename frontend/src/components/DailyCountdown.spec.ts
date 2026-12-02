import { mount } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { nextTick } from 'vue'
import DailyCountdown from './DailyCountdown.vue'

beforeEach(() => void vi.useFakeTimers())
afterEach(() => void vi.useRealTimers())

describe('DailyCountdown', () => {
  it('conta pelo relógio do servidor e avisa uma vez só na virada', async () => {
    let now = Date.parse('2026-12-03T02:59:58Z')
    const wrapper = mount(DailyCountdown, {
      props: {
        info: { day: '2026-12-02', renewsAt: '2026-12-03T03:00:00Z', serverTime: '2026-12-03T02:59:58Z' },
        clock: { now: () => now, remaining: () => 0 },
      },
    })
    expect(wrapper.text()).toContain('00:00:02')
    now += 5000
    vi.advanceTimersByTime(300)
    await nextTick()
    expect(wrapper.text()).toContain('00:00:00')
    now += 5000
    vi.advanceTimersByTime(3000)
    await nextTick()
    expect(wrapper.emitted('over')).toHaveLength(1)
  })

  it('sem desafio diário, não mostra contagem', () => {
    const wrapper = mount(DailyCountdown, {
      props: { info: { day: null, renewsAt: '2026-12-03T03:00:00Z', serverTime: '' }, clock: { now: () => 0, remaining: () => 0 } },
    })
    expect(wrapper.find('time').exists()).toBe(false)
  })
})
