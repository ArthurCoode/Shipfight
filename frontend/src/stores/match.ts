import { defineStore } from 'pinia'
import { computed, ref, shallowRef } from 'vue'
import { api } from '../api/http'
import type { MatchSnapshot, Submission } from '../api/types'
import { createServerClock, type ServerClock } from '../lib/serverClock'

/**
 * Estado da partida aberta. Regra da seção 15: NENHUMA regra de negócio decide nada aqui; o
 * cliente só exibe o que o servidor diz.
 *
 * Tempo real: SSE (EventSource), mas o SSE é OTIMIZAÇÃO, não fonte da verdade. Em toda
 * (re)conexão o snapshot é buscado de novo; assim um evento perdido nunca deixa a tela errada.
 */
export const useMatchStore = defineStore('match', () => {
  const snapshot = ref<MatchSnapshot | null>(null)
  const clock = shallowRef<ServerClock | null>(null)
  const submissions = ref<Submission[]>([])
  const connected = ref(false)
  const error = ref<string | null>(null)
  let source: EventSource | null = null
  let retry: ReturnType<typeof setTimeout> | undefined

  const matchId = computed(() => snapshot.value?.id ?? null)

  function applySnapshot(next: MatchSnapshot) {
    snapshot.value = next
    clock.value = createServerClock(next.serverTime) // ressincroniza o relógio a cada snapshot
  }

  async function refresh(id: string) {
    applySnapshot(await api.get<MatchSnapshot>(`/api/matches/${id}`))
    await refreshSubmissions()
  }

  async function refreshSubmissions() {
    const current = snapshot.value
    if (!current?.currentRound) {
      submissions.value = []
      return
    }
    submissions.value = await api.get<Submission[]>(
      `/api/matches/${current.id}/rounds/${current.currentRound}/submissions`,
    )
  }

  function connect(id: string) {
    disconnect()
    source = new EventSource(`/api/matches/${id}/events`) // o cookie de sessão vai sozinho
    source.onopen = () => {
      connected.value = true
      void refresh(id) // primeira conexão OU reconexão: o snapshot é a fonte da verdade
    }
    source.onerror = () => {
      connected.value = false // o EventSource reconecta sozinho; o onopen recarrega o estado
      // Menos quando o servidor RECUSA (ex.: 429): aí ele desiste de vez, e nós tentamos mais tarde.
      if (source?.readyState === EventSource.CLOSED) {
        clearTimeout(retry)
        retry = setTimeout(() => connect(id), 15_000)
      }
    }
    source.addEventListener('match.state', (event) => {
      applySnapshot(JSON.parse((event as MessageEvent).data))
    })
    for (const name of ['submission.received', 'evaluation.completed', 'round.started']) {
      source.addEventListener(name, () => void refreshSubmissions())
    }
  }

  function disconnect() {
    clearTimeout(retry)
    source?.close()
    source = null
    connected.value = false
  }

  async function start(id: string) {
    applySnapshot(await api.post<MatchSnapshot>(`/api/matches/${id}/start`))
  }

  async function abandon(id: string) {
    applySnapshot(await api.post<MatchSnapshot>(`/api/matches/${id}/abandon`))
  }

  async function submit(file: File) {
    const current = snapshot.value
    if (!current?.currentRound) {
      return
    }
    const form = new FormData()
    form.append('file', file)
    error.value = null
    await api.post(`/api/matches/${current.id}/rounds/${current.currentRound}/submissions`, form)
    await refreshSubmissions()
  }

  return {
    snapshot, clock, submissions, connected, error, matchId,
    refresh, refreshSubmissions, connect, disconnect, start, abandon, submit,
  }
})
