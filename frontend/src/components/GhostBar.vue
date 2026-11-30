<script setup lang="ts">
import { computed } from 'vue'
import type { GhostView, RoundView } from '../api/types'
import { ghostScore, revealedEvents } from '../lib/ghost'

const props = defineProps<{ ghost: GhostView; rounds: RoundView[]; serverNow: number; maxScore: number }>()

const revealed = computed(() => revealedEvents(props.ghost.events, props.rounds, props.serverNow))
const score = computed(() => ghostScore(revealed.value))
const percent = computed(() => Math.min(100, (score.value / props.maxScore) * 100))
const last = computed(() => revealed.value.at(-1))
</script>

<template>
  <div class="ghost panel">
    <div class="row" style="justify-content: space-between">
      <strong>👻 {{ ghost.displayName }}<span v-if="ghost.synthetic" class="muted small"> (sintético)</span></strong>
      <span class="score">{{ score.toFixed(2) }}</span>
    </div>
    <div class="bar" role="progressbar" :aria-valuenow="score" :aria-valuemax="maxScore">
      <div class="fill" :style="{ width: `${percent}%` }"></div>
    </div>
    <span class="muted small">
      {{ last ? `Rodada ${last.round}: ${last.passed}/${last.total} testes` : 'O fantasma ainda não submeteu nesta partida.' }}
    </span>
  </div>
</template>

<style scoped>
.ghost { display: flex; flex-direction: column; gap: .4rem; border-color: #a78bfa55; }
.score { color: var(--ghost); font-weight: 700; font-variant-numeric: tabular-nums; }
.bar { height: 8px; border-radius: 999px; background: var(--panel-2); overflow: hidden; }
.fill { height: 100%; background: var(--ghost); transition: width .6s ease; }
</style>
