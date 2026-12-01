<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import MatchRows from '../components/MatchRows.vue'
import EmptyState from '../components/ui/EmptyState.vue'
import ErrorState from '../components/ui/ErrorState.vue'
import { isActive } from '../lib/stats'
import { useArenaStore } from '../stores/arena'

const arena = useArenaStore()
onMounted(() => arena.load('history'))

const filters = [
  { id: 'all', label: 'Todas' }, { id: 'active', label: 'Em aberto' },
  { id: 'SOLO_GHOST', label: 'Fantasma' }, { id: 'DUEL', label: 'Duelos' },
] as const
const filter = ref<(typeof filters)[number]['id']>('all')
const shown = computed(() => (arena.history ?? []).filter((item) =>
  filter.value === 'all' || (filter.value === 'active' ? isActive(item) : item.mode === filter.value)))
</script>

<template>
  <div>
    <header class="page-head"><div><h1>Partidas</h1><p>Suas 100 partidas mais recentes. As que estão em aberto continuam correndo mesmo com a aba fechada.</p></div></header>
    <div class="filters" role="group" aria-label="Filtrar partidas">
      <button v-for="f in filters" :key="f.id" type="button" :aria-pressed="filter === f.id" @click="filter = f.id">{{ f.label }}</button>
    </div>
    <ErrorState v-if="arena.errors.history" :text="arena.errors.history" @retry="arena.load('history', true)" />
    <div v-if="!arena.history && !arena.errors.history" class="skeleton" style="height: 320px" />
    <div v-else-if="shown.length" class="panel"><MatchRows :items="shown" /></div>
    <EmptyState v-else-if="arena.history" icon="history" :title="filter === 'all' ? 'Nenhuma partida ainda' : 'Nada neste filtro'">
      <RouterLink class="btn sm" :to="{ name: 'play' }">Encontrar partida</RouterLink>
    </EmptyState>
  </div>
</template>

<style scoped>
.filters { display: flex; gap: 1.5rem; margin-bottom: 1.25rem; border-bottom: 1px solid var(--line); overflow-x: auto; }
.filters button { flex: none; min-height: 46px; padding: 0; font: 500 .9375rem var(--body); color: var(--silver-2); background: none; border: 0; border-bottom: 2px solid transparent; cursor: pointer; transition: color var(--fast), border-color var(--fast); }
.filters button:hover { color: var(--white); }
.filters button[aria-pressed="true"] { color: var(--white); border-color: var(--ember); }
</style>
