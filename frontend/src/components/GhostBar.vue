<script setup lang="ts">
import { computed } from 'vue'
import type { GhostView, RoundView } from '../api/types'
import { ghostScore, revealedEvents } from '../lib/ghost'
import { points } from '../lib/labels'

const props = defineProps<{ ghost: GhostView; rounds: RoundView[]; serverNow: number; maxScore: number; myScore: number }>()

const revealed = computed(() => revealedEvents(props.ghost.events, props.rounds, props.serverNow))
const score = computed(() => ghostScore(revealed.value))
const percent = (value: number) => `${Math.min(100, (value / props.maxScore) * 100)}%`
const last = computed(() => revealed.value.at(-1))
</script>

<template>
  <section class="race" aria-label="Você contra o fantasma">
    <div class="lane"><span>Você</span><div class="bar me"><i :style="{ width: percent(Number(myScore)) }" /></div><span class="num">{{ points(myScore) }}</span></div>
    <div class="lane"><span>{{ ghost.displayName }}</span><div class="bar"><i :style="{ width: percent(score) }" /></div><span class="num">{{ points(score) }}</span></div>
    <p class="muted small">{{ last ? `O fantasma fez ${last.passed}/${last.total} testes na rodada ${last.round}.` : 'O fantasma ainda não submeteu nesta partida.' }}{{ ghost.synthetic ? ' Fantasma sintético, gerado da solução de referência.' : '' }}</p>
  </section>
</template>

<style scoped>
.race { display: grid; gap: .5rem; }
.lane { display: grid; grid-template-columns: minmax(90px, 190px) 1fr 76px; align-items: center; gap: 1rem; font-size: .9375rem; }
.lane > span:first-child { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.lane .num { text-align: right; color: var(--white); font-weight: 600; }
.bar { height: 10px; overflow: hidden; background: var(--raised); transform: skewX(-20deg); }
.bar i { display: block; height: 100%; background: var(--silver-2); transition: width .7s var(--ease); }
.bar.me i { background: var(--ember); }
@media (max-width: 560px) { .lane { grid-template-columns: 1fr auto; gap: .25rem 1rem; } .bar { grid-column: 1 / -1; grid-row: 2; } }
</style>
