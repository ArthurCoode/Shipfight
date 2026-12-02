import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'
import type { MatchSnapshot } from '../api/types'
import DuelRoom from './DuelRoom.vue'

const room = (over: Partial<MatchSnapshot>) => ({
  inviteCode: 'abc123', ranked: false, ready: false, opponent: null, ...over,
}) as MatchSnapshot
const bia = { displayName: 'Bia', ready: false, score: 0, result: null, finishedRound: false }
const open = (over: Partial<MatchSnapshot>) => mount(DuelRoom, { props: { match: room(over), busy: false } })

describe('DuelRoom', () => {
  it('sem adversário, mostra o link e não deixa ficar pronto', () => {
    const wrapper = open({})
    expect(wrapper.find('input').element.value).toMatch(/\/convite\/abc123$/)
    expect(wrapper.find('button.primary').exists()).toBe(false)
    expect(wrapper.text()).toContain('não altera o rating')
  })

  it('com adversário, o link some e dá para ficar pronto', async () => {
    const wrapper = open({ opponent: bia, ranked: true })
    expect(wrapper.find('input').exists()).toBe(false)
    expect(wrapper.text()).toContain('vale rating')
    await wrapper.find('button.primary').trigger('click')
    expect(wrapper.emitted('ready')).toHaveLength(1)
  })

  it('já pronto, o botão trava', () => {
    expect(open({ opponent: bia, ready: true }).find('button.primary').attributes('disabled')).toBeDefined()
  })

  it('nome do adversário nunca é interpretado como HTML', () => {
    const wrapper = open({ opponent: { ...bia, displayName: '<img src=x>' } })
    expect(wrapper.find('img').exists()).toBe(false)
  })
})
