import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError, api, readCookie } from './http'

afterEach(() => {
  vi.unstubAllGlobals()
  document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT'
})

function jsonResponse(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

describe('readCookie', () => {
  it('lê um cookie pelo nome', () => {
    expect(readCookie('XSRF-TOKEN', 'a=1; XSRF-TOKEN=abc%3D%3D; b=2')).toBe('abc==')
    expect(readCookie('XSRF-TOKEN', 'a=1')).toBeNull()
  })
})

describe('request', () => {
  it('manda o token CSRF do cookie no header em POST, mas não em GET', async () => {
    document.cookie = 'XSRF-TOKEN=token-123'
    // Uma Response NOVA por chamada: o corpo de uma Response só pode ser lido uma vez.
    const fetchMock = vi.fn().mockImplementation(async () => jsonResponse(200, { ok: true }))
    vi.stubGlobal('fetch', fetchMock)

    await api.post('/api/matches', { kitId: 'api-tarefas' })
    await api.get('/api/me')

    const [, post] = fetchMock.mock.calls[0]
    expect(post.headers['X-XSRF-TOKEN']).toBe('token-123')
    expect(post.credentials).toBe('same-origin')
    const [, get] = fetchMock.mock.calls[1]
    expect(get.headers['X-XSRF-TOKEN']).toBeUndefined()
  })

  it('converte Problem Details em ApiError com o code', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(
      jsonResponse(409, { status: 409, code: 'SUBMISSION_LATE', detail: 'o prazo terminou' })))

    const error = await api.get('/api/x').catch((e) => e)
    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({ status: 409, code: 'SUBMISSION_LATE', message: 'o prazo terminou' })
  })
})
