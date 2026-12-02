/**
 * O link do repositório de cada partida fica no navegador (localStorage): é a escolha do jogador,
 * não um dado do servidor. O servidor recebe o link a cada envio e valida tudo de novo (ADR 0032).
 */
const key = (matchId: string) => `shipfight.repo.${matchId}`

export interface SavedRepo {
  url: string
  /** Nome sugerido para o repositório novo, sorteado uma vez por partida. */
  name: string
}

function read(matchId: string): Partial<SavedRepo> {
  try {
    return JSON.parse(localStorage.getItem(key(matchId)) ?? '{}')
  } catch {
    return {}
  }
}

function write(matchId: string, value: Partial<SavedRepo>) {
  try {
    localStorage.setItem(key(matchId), JSON.stringify(value))
  } catch {
    // navegação privada sem armazenamento: o jogador cola o link de novo
  }
}

export function savedRepo(matchId: string): string {
  return read(matchId).url ?? ''
}

export function saveRepo(matchId: string, url: string) {
  write(matchId, { ...read(matchId), url })
}

/**
 * Nome sugerido com um sufixo aleatório: o repositório é público, e um nome previsível
 * ("shipfight-<desafio>") deixaria o adversário de um duelo achar o código pelo nome.
 */
export function suggestedName(matchId: string, kitId: string): string {
  const saved = read(matchId).name
  if (saved) return saved
  const bytes = crypto.getRandomValues(new Uint8Array(3))
  const suffix = Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('')
  const name = `shipfight-${kitId}-${suffix}`.slice(0, 100)
  write(matchId, { ...read(matchId), name })
  return name
}

/** Parâmetros documentados do github.com/new: nome, descrição e visibilidade já preenchidos. */
export function newGithubRepoUrl(name: string, kitTitle: string): string {
  const params = new URLSearchParams({ name, description: `Shipfight: ${kitTitle}`, visibility: 'public' })
  return `https://github.com/new?${params}`
}

/** Só uma checagem rápida para a tela; quem decide é o servidor. */
export function looksLikeRepo(url: string): boolean {
  return /^(https:\/\/)?(www\.)?(github|gitlab)\.com\/[\w.-]+\/[\w.-]+/i.test(url.trim())
}

/** "github.com/ana/r/" → "https://github.com/ana/r.git", para o "git remote add". */
export function remoteUrl(url: string): string {
  const clean = url.trim().replace(/\/+$/, '').replace(/\.git$/, '')
  return `${/^https:\/\//i.test(clean) ? clean : `https://${clean.replace(/^\w+:\/\//, '')}`}.git`
}

export const shortCommit = (commit: string | null | undefined) => (commit ? commit.slice(0, 7) : '')
