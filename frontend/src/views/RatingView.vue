<script setup lang="ts">
import { computed, onMounted } from 'vue'
import RatingBand from '../components/RatingBand.vue'
import EmptyState from '../components/ui/EmptyState.vue'
import ErrorState from '../components/ui/ErrorState.vue'
import { languageLabel, tierLabel } from '../lib/labels'
import { useArenaStore } from '../stores/arena'

const arena = useArenaStore()
onMounted(() => Promise.all([arena.load('ratings'), arena.load('kits')]))
const ranked = computed(() => [...(arena.ratings ?? [])].sort((a, b) => b.rating - a.rating))
</script>

<template>
  <div>
    <header class="page-head"><div><h1>Rating</h1><p>Sua classificação por linguagem e faixa, da maior nota para a menor. Só você vê estes números.</p></div></header>
    <ErrorState v-if="arena.errors.ratings" :text="arena.errors.ratings" @retry="arena.load('ratings', true)" />
    <div v-if="!arena.ratings && !arena.errors.ratings" class="skeleton" style="height: 220px" />
    <ol v-else-if="ranked.length" class="list">
      <li v-for="(r, index) in ranked" :key="r.language + r.tier" class="panel">
        <span class="pos num">{{ index + 1 }}</span>
        <div><h2>{{ languageLabel(r.language) }} {{ tierLabel[r.tier] }}</h2><span class="muted small">{{ r.games }} {{ r.games === 1 ? 'duelo' : 'duelos' }}</span></div>
        <strong class="num">{{ Math.round(r.rating) }}<small> ± {{ Math.round(r.deviation) }}</small></strong>
        <RatingBand :rating="Number(r.rating)" :deviation="Number(r.deviation)" />
      </li>
    </ol>
    <EmptyState v-else-if="arena.ratings" icon="rating" title="Você ainda não tem nota"
                :text="arena.hasRanked ? 'Vença, perca ou empate um duelo em desafio competitivo para entrar na classificação.' : 'Só duelos em desafios competitivos valem rating, e nenhum está publicado agora. Os duelos de treino continuam abertos.'">
      <RouterLink class="btn sm" :to="{ name: 'play', query: { modo: 'duelo' } }">Abrir um duelo</RouterLink>
    </EmptyState>

    <section class="rules" aria-labelledby="regras">
      <h2 id="regras">Como a nota muda</h2>
      <dl>
        <div><dt>Ponto de partida</dt><dd>Todos começam em <span class="num">1500 ± 350</span>. O sistema é o Glicko-2.</dd></div>
        <div><dt>Incerteza</dt><dd>O número depois do ± diz o quanto o sistema confia na nota. Ele cai a cada duelo jogado.</dd></div>
        <div><dt>O que conta</dt><dd>Duelos em desafios competitivos, inclusive vitória por W.O. Partidas contra fantasma, de treino e anuladas não mudam a nota.</dd></div>
      </dl>
    </section>
  </div>
</template>

<style scoped>
.list { display: grid; gap: 1rem; }
.list li { display: grid; grid-template-columns: 2.5rem minmax(0, 1fr) auto minmax(220px, 1.2fr); gap: 1rem 1.5rem; align-items: center; }
.pos { font-size: 1.5rem; color: var(--silver-2); }
.list strong { font-size: 2.25rem; color: var(--white); font-weight: 600; }
.list small { font-size: 1rem; color: var(--silver-2); font-weight: 400; }
.rules { margin-top: 3rem; }
.rules dl { margin-top: 1rem; border-bottom: 1px solid var(--line); }
.rules dl > div { display: grid; grid-template-columns: 200px 1fr; gap: 1rem; padding: 1rem 0; border-top: 1px solid var(--line); }
.rules dt { color: var(--white); font-weight: 600; }
.rules dd { color: var(--silver-2); max-width: 68ch; }
.rules dd .num { color: var(--silver); }
@media (max-width: 900px) { .list li { grid-template-columns: 2rem 1fr auto; } .list .band { grid-column: 1 / -1; } }
@media (max-width: 560px) { .rules dl > div { grid-template-columns: 1fr; gap: .25rem; } .list strong { font-size: 1.6rem; } }
</style>
