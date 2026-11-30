import { describe, expect, it } from 'vitest'
import { renderMarkdown } from './markdown'

describe('renderMarkdown', () => {
  it('renderiza o enunciado', () => {
    const html = renderMarkdown('# Rodada 1\n\nUse `title.strip()`.')
    expect(html).toContain('<h1>Rodada 1</h1>')
    expect(html).toContain('<code>title.strip()</code>')
  })

  /**
   * Confere o DOM resultante, não o texto: HTML cru vira texto ESCAPADO ("&lt;img ... onerror=..."),
   * que é inofensivo. O que não pode existir são elementos ou atributos ativos.
   */
  it('não deixa passar HTML ativo', () => {
    const html = renderMarkdown('<script>alert(1)</script>\n\n<img src=x onerror="alert(1)">\n\n[x](javascript:alert(1))')
    const dom = new DOMParser().parseFromString(html, 'text/html')

    expect(dom.querySelectorAll('script, img, iframe')).toHaveLength(0)
    const attributes = [...dom.querySelectorAll('*')].flatMap((element) => [...element.attributes].map((a) => a.name))
    expect(attributes.filter((name) => name.startsWith('on'))).toEqual([])
    const links = [...dom.querySelectorAll('a')].map((a) => a.getAttribute('href') ?? '')
    expect(links.filter((href) => href.toLowerCase().startsWith('javascript:'))).toEqual([])
  })
})
