<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { api } from '../api/http'
import type { HistoryItem } from '../api/types'

const items = ref<HistoryItem[]>([])
const loading = ref(true)
const error = ref<string | null>(null)

onMounted(async () => {
  try {
    items.value = await api.get<HistoryItem[]>('/api/matches')
  } catch {
    error.value = 'Não foi possível carregar o histórico.'
  } finally {
    loading.value = false
  }
})

const stateLabel: Record<string, string> = {
  CREATED: 'Não iniciada', ROUND_ACTIVE: 'Em andamento', ROUND_EVALUATING: 'Em andamento',
  FINISHED: 'Terminada', ABANDONED: 'Abandonada',
}
</script>

<template>
  <section class="stack">
    <h1>Minhas partidas</h1>
    <p v-if="loading" class="muted">Carregando…</p>
    <p v-if="error" class="error">{{ error }}</p>
    <p v-if="!loading && !error && items.length === 0" class="muted">Nenhuma partida ainda. <RouterLink to="/">Jogue a primeira.</RouterLink></p>
    <div v-if="items.length" class="panel">
      <table>
        <thead><tr><th>Quando</th><th>Desafio</th><th>Faixa</th><th>Adversário</th><th>Situação</th><th>Pontos</th><th></th></tr></thead>
        <tbody>
          <tr v-for="item in items" :key="item.id">
            <td>{{ new Date(item.createdAt).toLocaleString('pt-BR') }}</td>
            <td>{{ item.kitTitle }}</td>
            <td>{{ item.tier }}</td>
            <td>{{ item.mode === 'DUEL' ? (item.opponent ?? '—') : 'Fantasma' }}</td>
            <td>
              <span v-if="item.result" class="badge" :class="item.result">{{ item.result }}</span>
              <span v-else class="muted">{{ stateLabel[item.state] }}</span>
            </td>
            <td>{{ item.finalScore === null ? '—' : Number(item.finalScore).toFixed(2) }}</td>
            <td>
              <RouterLink v-if="item.state === 'FINISHED'" :to="{ name: 'result', params: { id: item.id } }">Resultado</RouterLink>
              <RouterLink v-else-if="item.state !== 'ABANDONED'" :to="{ name: 'match', params: { id: item.id } }">Abrir</RouterLink>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
  </section>
</template>
