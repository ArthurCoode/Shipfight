import { beforeEach, describe, expect, it } from 'vitest'
import { looksLikeRepo, newGithubRepoUrl, remoteUrl, savedRepo, saveRepo, suggestedName } from './repo'

describe('repo', () => {
  beforeEach(() => localStorage.clear())

  it('sugere um nome com sufixo aleatório e o mantém na partida', () => {
    const name = suggestedName('m1', 'api-tarefas')
    expect(name).toMatch(/^shipfight-api-tarefas-[0-9a-f]{6}$/)
    expect(suggestedName('m1', 'api-tarefas')).toBe(name)
    expect(suggestedName('m2', 'api-tarefas')).not.toBe(name)
  })

  it('abre o github.com/new com nome e visibilidade preenchidos', () => {
    const url = new URL(newGithubRepoUrl('shipfight-x-abc123', 'API de Tarefas'))
    expect(url.origin + url.pathname).toBe('https://github.com/new')
    expect(url.searchParams.get('name')).toBe('shipfight-x-abc123')
    expect(url.searchParams.get('visibility')).toBe('public')
  })

  it('guarda o link por partida sem perder o nome sugerido', () => {
    const name = suggestedName('m1', 'k')
    saveRepo('m1', 'https://github.com/ana/r')
    expect(savedRepo('m1')).toBe('https://github.com/ana/r')
    expect(suggestedName('m1', 'k')).toBe(name)
    expect(savedRepo('m2')).toBe('')
  })

  it('reconhece links do GitHub e do GitLab', () => {
    expect(looksLikeRepo('github.com/ana/r')).toBe(true)
    expect(looksLikeRepo('https://gitlab.com/g/r')).toBe(true)
    expect(looksLikeRepo('https://bitbucket.org/a/r')).toBe(false)
  })
})

describe('remoteUrl', () => {
  it('sempre dá um endereço https terminado em .git', () => {
    expect(remoteUrl('github.com/ana/r')).toBe('https://github.com/ana/r.git')
    expect(remoteUrl('https://github.com/ana/r/')).toBe('https://github.com/ana/r.git')
    expect(remoteUrl('https://gitlab.com/g/r.git')).toBe('https://gitlab.com/g/r.git')
  })
})
