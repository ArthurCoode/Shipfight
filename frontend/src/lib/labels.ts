import { ApiError } from '../api/http'
import type { HistoryItem, Tier } from '../api/types'

/** Textos de tela para os códigos da API. Nenhuma regra mora aqui. */
export const tierLabel: Record<Tier, string> = { JUNIOR: 'Júnior', PLENO: 'Pleno', SENIOR: 'Sênior' }

const languages: Record<string, string> = { python: 'Python', javascript: 'JavaScript', typescript: 'TypeScript', java: 'Java', php: 'PHP' }
export const languageLabel = (language: string) => languages[language] ?? language

export const starterUrl = (kitId: string, language: string) =>
  `/api/kits/${encodeURIComponent(kitId)}/starter.zip?language=${encodeURIComponent(language)}`

export const caseLabel: Record<string, string> = {
  PASSED: 'Passou', FAILED: 'Resposta diferente', TIMEOUT: 'Tempo esgotado', CRASHED: 'Programa caiu',
  INVALID_OUTPUT: 'Saída inválida', RUNNER_ABORTED: 'Não rodou',
}

export const rejectLabel: Record<string, string> = {
  INVALID_ZIP: 'o arquivo não é um zip', MISSING_MAIN: 'falta o arquivo principal na raiz', EMPTY: 'o zip está vazio',
  TOO_LARGE: 'zip acima de 256 KB', TOO_MANY_FILES: 'mais de 20 arquivos', EXTENSION_NOT_ALLOWED: 'tipo de arquivo não aceito',
  INVALID_PATH: 'caminho não permitido', SYMLINK: 'link simbólico', DUPLICATE_ENTRY: 'arquivo repetido',
  UNCOMPRESSED_TOO_LARGE: 'mais de 1 MB descompactado',
}

const errors: Record<string, string> = {
  INVALID_CREDENTIALS: 'E-mail ou senha inválidos.',
  EMAIL_TAKEN: 'Já existe uma conta com este e-mail.',
  VALIDATION_FAILED: 'Confira os campos. A senha precisa ter de 8 a 72 caracteres (letras com acento contam por dois).',
  TOO_MANY_LOGIN_ATTEMPTS: 'Muitas tentativas. Aguarde alguns minutos e tente de novo.',
  TOO_MANY_REGISTRATIONS: 'Muitos cadastros a partir desta rede. Tente mais tarde.',
  RATE_LIMITED: 'Muitas ações em pouco tempo. Aguarde alguns segundos.',
  TOO_MANY_OPEN_DUELS: 'Você já tem 3 salas abertas. Cancele uma em Partidas.',
  TOO_MANY_ACTIVE_MATCHES: 'Você já tem 3 partidas em andamento. Termine ou desista de uma em Partidas.',
  INVITE_NOT_FOUND: 'Este convite não existe ou já foi encerrado.',
  DUEL_FULL: 'Este duelo já tem dois jogadores.',
  DAILY_EXPIRED: 'Este desafio saiu de cartaz. Escolha um dos de hoje.',
  DUEL_WAITING_OPPONENT: 'O adversário ainda não entrou.',
  SUBMISSION_LATE: 'O prazo da rodada já terminou.',
  SUBMISSION_LIMIT: 'Você usou as 10 tentativas desta rodada.',
  ROUND_NOT_ACTIVE: 'A rodada não está aberta para envio.',
  UPLOAD_TOO_LARGE: 'O arquivo passa de 512 KB.',
  MATCH_NOT_FINISHED: 'A partida ainda não terminou.',
  MATCH_NOT_FOUND: 'Esta partida não existe ou não é sua.',
  ROUND_FINISHED: 'Você já concluiu esta rodada.',
  REPO_UNAVAILABLE: 'GitHub ou GitLab não responderam agora. Tente de novo em instantes, ou envie o .zip.',
  INVITE_REQUIRED: 'O cadastro está aberto só para convidados. Informe o código do convite.',
  INVALID_INVITE: 'Convite inválido, vencido ou já usado.',
  INVALID_RESET: 'Este link de redefinição não vale mais. Peça um novo ao organizador.',
  WRONG_PASSWORD: 'A senha atual está incorreta.',
  HAS_ACTIVE_MATCHES: 'Você tem partidas em aberto. Termine ou desista delas em Partidas antes de excluir a conta.',
}

export function explain(error: unknown, fallback = 'Não foi possível falar com o servidor.'): string {
  if (!(error instanceof ApiError)) return fallback
  if (error.code === 'SUBMISSION_REJECTED') {
    const [code] = error.message.split(':')
    const reason = rejectLabel[code]
    return reason ? `Envio recusado: ${reason}.` : error.message
  }
  const message = error.message ? error.message.charAt(0).toUpperCase() + error.message.slice(1) : ''
  return errors[error.code] ?? (error.status >= 500 ? fallback : message || fallback)
}

export interface Outcome { text: string; tone: 'ok' | 'bad' | 'live' | 'mute' }

export function outcome(item: Pick<HistoryItem, 'state' | 'result' | 'mode'>): Outcome {
  if (item.result === 'WIN') return { text: item.state === 'ABANDONED' ? 'Vitória por W.O.' : 'Vitória', tone: 'ok' }
  if (item.result === 'LOSS') return { text: 'Derrota', tone: 'bad' }
  if (item.result === 'DRAW') return { text: 'Empate', tone: 'mute' }
  if (item.result === 'ABANDONED') return { text: 'Desistência', tone: 'bad' }
  if (item.state === 'CREATED') return { text: item.mode === 'DUEL' ? 'Sala aberta' : 'Não iniciada', tone: 'live' }
  if (item.state === 'ROUND_ACTIVE') return { text: 'Em andamento', tone: 'live' }
  if (item.state === 'ROUND_EVALUATING') return { text: 'Avaliando', tone: 'live' }
  return { text: item.state === 'ABANDONED' ? 'Encerrada' : 'Terminada', tone: 'mute' }
}

export const points = (value: number | null | undefined) =>
  value === null || value === undefined ? '—' : Number(value).toLocaleString('pt-BR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

export const duration = (seconds: number | null) =>
  seconds === null ? '—' : `${Math.floor(seconds / 60)}m${String(seconds % 60).padStart(2, '0')}s`

export const when = (iso: string) =>
  new Date(iso).toLocaleString('pt-BR', { day: '2-digit', month: 'short', hour: '2-digit', minute: '2-digit' })
