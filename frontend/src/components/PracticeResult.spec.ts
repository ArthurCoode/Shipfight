import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'
import type { Practice } from '../api/types'
import PracticeResult from './PracticeResult.vue'

const base: Practice = { id: 1, receivedAt: '2026-12-01T12:00:00Z', status: 'DONE', passed: 1, total: 2, cases: [], stderr: null, feedback: [], commit: null }

describe('PracticeResult', () => {
  it('mostra o esperado do caso público que falhou e o stderr', () => {
    const wrapper = mount(PracticeResult, {
      props: {
        practice: {
          ...base, stderr: 'Traceback: NameError',
          cases: [
            { name: 'pub_r1_ok', round: 1, status: 'PASSED', detail: null },
            { name: 'pub_r1_vazio', round: 1, status: 'FAILED', detail: 'esperado: {"ok": false}' },
          ],
        },
      },
    })
    expect(wrapper.text()).toContain('1/2')
    expect(wrapper.text()).not.toContain('pub_r1_ok') // só os que falharam
    expect(wrapper.find('details[open] pre').text()).toContain('esperado')
    expect(wrapper.text()).toContain('NameError')
  })

  it('na fila, avisa que os envios que valem ponto passam na frente', () => {
    const wrapper = mount(PracticeResult, { props: { practice: { ...base, status: 'QUEUED', passed: null, total: null } } })
    expect(wrapper.text()).toContain('passam na frente')
  })
})
