/**
 * Cliente HTTP da API. Três regras (seções 14 e 15):
 *  - sessão em cookie: `credentials: 'same-origin'`, nada de token em localStorage;
 *  - CSRF: o valor do cookie XSRF-TOKEN vai no header X-XSRF-TOKEN em todo método que altera algo;
 *  - erros em Problem Details (RFC 7807) viram ApiError, com o `code` estável para a tela tratar.
 */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    message: string,
  ) {
    super(message)
  }
}

/** O enunciado é text/markdown: aceitar só JSON faz a API responder 406. */
const ACCEPT = 'application/json, text/markdown'

const SAFE_METHODS = new Set(['GET', 'HEAD', 'OPTIONS'])

export function readCookie(name: string, cookieString: string = document.cookie): string | null {
  for (const part of cookieString.split(';')) {
    const [key, ...value] = part.trim().split('=')
    if (key === name) {
      return decodeURIComponent(value.join('='))
    }
  }
  return null
}

async function ensureCsrfCookie(): Promise<string> {
  let token = readCookie('XSRF-TOKEN')
  if (!token) {
    await fetch('/api/auth/csrf', { credentials: 'same-origin' })
    token = readCookie('XSRF-TOKEN')
  }
  return token ?? ''
}

export async function request<T>(method: string, path: string, body?: unknown): Promise<T> {
  const headers: Record<string, string> = { Accept: ACCEPT }
  let payload: BodyInit | undefined
  if (body instanceof FormData) {
    payload = body // o navegador define o Content-Type multipart com o boundary
  } else if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }
  if (!SAFE_METHODS.has(method)) {
    headers['X-XSRF-TOKEN'] = await ensureCsrfCookie()
  }

  const response = await fetch(path, { method, headers, body: payload, credentials: 'same-origin' })
  if (!response.ok) {
    let code = `HTTP_${response.status}`
    let detail = response.statusText
    try {
      const problem = await response.json()
      code = problem.code ?? code
      detail = problem.detail ?? detail
    } catch {
      // corpo vazio (ex.: 401 sem Problem Details)
    }
    throw new ApiError(response.status, code, detail)
  }
  if (response.status === 204) {
    return undefined as T
  }
  const type = response.headers.get('Content-Type') ?? ''
  return (type.includes('json') ? await response.json() : await response.text()) as T
}

export const api = {
  get: <T>(path: string) => request<T>('GET', path),
  post: <T>(path: string, body?: unknown) => request<T>('POST', path, body),
  delete: <T>(path: string, body?: unknown) => request<T>('DELETE', path, body),
}
