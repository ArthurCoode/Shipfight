<script setup lang="ts">
import type { HistoryItem } from '../api/types'
import { outcome, points, tierLabel, when } from '../lib/labels'
import { isActive } from '../lib/stats'

defineProps<{ items: HistoryItem[] }>()
</script>

<template>
  <table class="table cards">
    <thead><tr><th>Desafio</th><th>Adversário</th><th>Quando</th><th>Resultado</th><th>Pontos</th><th class="end"><span class="sr-only">Ação</span></th></tr></thead>
    <tbody>
      <tr v-for="item in items" :key="item.id" class="hit">
        <td data-label="Desafio"><span><strong>{{ item.kitTitle }}</strong><small class="muted">{{ item.language }} · {{ tierLabel[item.tier] }}</small></span></td>
        <td data-label="Adversário">{{ item.mode === 'DUEL' ? (item.opponent ?? '—') : 'Fantasma' }}</td>
        <td data-label="Quando" class="muted when">{{ when(item.createdAt) }}</td>
        <td data-label="Resultado"><span class="tag" :class="outcome(item).tone">{{ outcome(item).text }}</span></td>
        <td data-label="Pontos" class="num">{{ points(item.finalScore) }}</td>
        <td class="end">
          <RouterLink v-if="item.state === 'FINISHED'" class="link" :to="{ name: 'result', params: { id: item.id } }">Resultado</RouterLink>
          <RouterLink v-else class="link" :to="{ name: 'match', params: { id: item.id } }">{{ isActive(item) ? 'Abrir' : 'Ver' }}</RouterLink>
        </td>
      </tr>
    </tbody>
  </table>
</template>

<style scoped>small { display: block; font-size: .84rem; } .when { white-space: nowrap; } strong { color: var(--white); font-weight: 600; } .link { display: inline-block; padding: .35rem 0; }</style>
