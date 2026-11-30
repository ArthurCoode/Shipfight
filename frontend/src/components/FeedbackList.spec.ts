import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'
import FeedbackList from './FeedbackList.vue'

describe('FeedbackList', () => {
  it('mostra o nome do caso como código', () => {
    const wrapper = mount(FeedbackList, {
      props: {
        messages: [{ type: 'TIMEOUT', caseName: 'r1_loop', caseRound: 1, text: 'O caso `r1_loop` excedeu 2000 ms.' }],
      },
    })
    expect(wrapper.find('code').text()).toBe('r1_loop')
    expect(wrapper.text()).toContain('excedeu 2000 ms.')
  })

  it('nunca interpreta o texto como HTML', () => {
    const wrapper = mount(FeedbackList, {
      props: { messages: [{ type: 'HINT', caseName: null, caseRound: null, text: '<img src=x onerror=alert(1)> `<b>x</b>`' }] },
    })
    expect(wrapper.find('img').exists()).toBe(false)
    expect(wrapper.find('b').exists()).toBe(false)
    expect(wrapper.text()).toContain('<img src=x onerror=alert(1)>')
  })

  it('sem mensagens, não renderiza nada', () => {
    expect(mount(FeedbackList, { props: { messages: [] } }).find('ul').exists()).toBe(false)
  })
})
