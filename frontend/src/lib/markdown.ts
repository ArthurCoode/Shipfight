import DOMPurify from 'dompurify'
import MarkdownIt from 'markdown-it'

// html: false → HTML cru dentro do Markdown vira texto. O DOMPurify é a segunda barreira (seção 15):
// o enunciado vem do kit, mas o front não deve confiar em nenhum HTML que receba.
const md = new MarkdownIt({ html: false, linkify: true })

export function renderMarkdown(source: string): string {
  return DOMPurify.sanitize(md.render(source))
}
