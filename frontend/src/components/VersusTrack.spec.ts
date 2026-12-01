import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'
import VersusTrack from './VersusTrack.vue'

const open = (state: 'creating' | 'searching' | 'found' | 'ready', rival: string | null = null) =>
  mount(VersusTrack, { props: { state, me: 'Ana', rival }, global: { stubs: { Transition: false } } })

describe('VersusTrack', () => {
  it('procurando: vaga aberta, sem inventar adversário', () => {
    const wrapper = open('searching')
    expect(wrapper.find('.rival').classes()).toContain('empty')
    expect(wrapper.find('.rival').text()).toContain('Vaga aberta')
    expect(wrapper.classes()).toContain('moving')
  })

  it('mesmo com um nome, só mostra o adversário quando o estado diz que ele entrou', () => {
    expect(open('creating', 'Bia').text()).not.toContain('Bia')
    const found = open('found', 'Bia')
    expect(found.text()).toContain('Bia')
    expect(found.classes()).not.toContain('moving')
  })

  it('nome do adversário nunca é interpretado como HTML', () => {
    expect(open('ready', '<img src=x>').find('img').exists()).toBe(false)
  })
})
