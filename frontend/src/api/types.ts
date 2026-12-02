// Tipos das respostas da API (espelham os records Java do arena-api).

export type MatchState = 'CREATED' | 'ROUND_ACTIVE' | 'ROUND_EVALUATING' | 'FINISHED' | 'ABANDONED'
export type MatchMode = 'SOLO_GHOST' | 'DUEL'
export type Tier = 'JUNIOR' | 'PLENO' | 'SENIOR'
export type MatchResultCode = 'WIN' | 'LOSS' | 'DRAW' | 'ABANDONED' | null

export interface User {
  id: number
  email: string
  displayName: string
}

export interface KitRound {
  number: number
  title: string
  durationSeconds: number
}

export interface Kit {
  id: string
  version: string
  title: string
  language: string
  ranked: boolean
  rounds: KitRound[]
  summary: string
  tier: Tier | null // null = aceita qualquer faixa
  day: string | null // null = permanente
  languages: { id: string; label: string; mainFile: string }[]
}

export interface DailyInfo {
  day: string | null
  renewsAt: string
  serverTime: string
}

export interface RoundView {
  number: number
  title: string
  startsAt: string
  endsAt: string
}

export interface GhostEvent {
  round: number
  atSeconds: number
  passed: number
  total: number
  score: number
}

export interface GhostView {
  displayName: string
  synthetic: boolean
  finalScore: number | null
  events: GhostEvent[]
}

export interface RoundScoreView {
  round: number
  points: number
  evaluation: 'NONE' | 'PENDING' | 'DONE' | 'RUNNER_ABORTED'
}

export interface MatchSnapshot {
  id: string
  kitId: string
  kitVersion: string
  kitTitle: string
  mode: MatchMode
  tier: Tier
  state: MatchState
  currentRound: number | null
  totalRounds: number
  serverTime: string
  round: RoundView | null
  rounds: RoundView[]
  myScore: number
  maxScore: number
  myRounds: RoundScoreView[]
  ghost: GhostView | null
  result: MatchResultCode
  ranked: boolean
  inviteCode: string | null // só antes do início
  ready: boolean
  opponent: OpponentView | null
  language: { id: string; label: string; mainFile: string; extensions: string[] }
  finishedRound: boolean // você concluiu a rodada atual antes do prazo
}

export interface OpponentView {
  displayName: string
  ready: boolean
  score: number // só as rodadas já fechadas
  result: MatchResultCode
  finishedRound: boolean
}

export interface DuelInvite {
  matchId: string
  kitId: string
  kitTitle: string
  tier: Tier
  ranked: boolean
  hostName: string
  language: string
  languageLabel: string
  joined: boolean
}

export interface Rating {
  language: string
  tier: Tier
  rating: number
  deviation: number
  games: number
}

export interface FeedbackMessage {
  type: 'ALL_PASSED' | 'REGRESSION' | 'TIMEOUT' | 'INVALID_OUTPUT' | 'CRASHED' | 'RUNNER_ABORTED' | 'HINT'
  caseName: string | null
  caseRound: number | null
  text: string
}

export interface CaseView {
  name: string
  round: number
  status: string
}

export interface Evaluation {
  status: 'QUEUED' | 'RUNNING' | 'DONE' | 'FAILED' | 'CANCELLED'
  passed: number | null
  total: number | null
  score: number | null
  cases: CaseView[]
  feedback: FeedbackMessage[]
}

/** Teste com os casos PÚBLICOS: o detalhe (enviado, esperado, recebido) e o stderr vêm completos. */
export interface PracticeCase {
  name: string
  round: number
  status: string
  detail: string | null
}

export interface Practice {
  id: number
  receivedAt: string
  status: 'QUEUED' | 'RUNNING' | 'DONE' | 'FAILED' | 'CANCELLED'
  passed: number | null
  total: number | null
  cases: PracticeCase[]
  stderr: string | null
  feedback: FeedbackMessage[]
  commit: string | null
}

/** Resposta de "Verificar": o repositório existe, é público e tem o arquivo principal na raiz. */
export interface RepoCheck {
  repo: string
  commit: string
  files: number
  skipped: number
}

export interface Submission {
  id: number
  status: 'ACCEPTED' | 'LATE' | 'REJECTED'
  rejectReason: string | null
  receivedAt: string
  evaluation: Evaluation | null
  commit: string | null // envio por repositório: o commit avaliado
}

export interface RoundResult {
  round: number
  title: string
  passed: number
  total: number
  points: number
  submissionSeconds: number | null
  evaluation: string
  cases: CaseView[]
  feedback: FeedbackMessage[]
}

export interface MatchResult {
  id: string
  kitTitle: string
  tier: Tier
  finalScore: number
  maxScore: number
  result: MatchResultCode
  decidedBy: 'FINAL_SCORE' | 'LAST_ROUND_SCORE' | 'SUBMISSION_TIME' | 'NONE' | null
  rounds: RoundResult[]
  ghost: {
    displayName: string
    synthetic: boolean
    finalScore: number
    rounds: { round: number; passed: number; total: number; points: number; atSeconds: number }[]
  } | null
  mode: MatchMode
  ranked: boolean
  opponent: {
    displayName: string
    finalScore: number
    rounds: { round: number; passed: number; total: number; points: number; submissionSeconds: number | null }[]
  } | null
  rating: { before: number; after: number } | null
  language: string
}

export interface HistoryItem {
  id: string
  kitId: string
  kitTitle: string
  tier: Tier
  state: MatchState
  createdAt: string
  finalScore: number | null
  result: MatchResultCode
  mode: MatchMode
  opponent: string | null
  language: string
}
