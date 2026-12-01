<script setup lang="ts">
import { computed } from 'vue'
import { points as format, when } from '../lib/labels'
import type { ScorePoint } from '../lib/stats'

// Barras a partir de zero: altura é a pontuação. Vitória tem preenchimento; o resto, só contorno,
// então o resultado não depende da cor.
const props = defineProps<{ points: ScorePoint[] }>()
const max = computed(() => Math.max(...props.points.map((p) => p.score), 1))
const label = (p: ScorePoint) => `${when(p.createdAt)}: ${format(p.score)} pontos${p.result === 'WIN' ? ', vitória' : ''}`
</script>

<template>
  <div class="chart">
    <div class="scale num" aria-hidden="true"><span>{{ Math.round(max) }}</span><span>{{ Math.round(max / 2) }}</span><span>0</span></div>
    <ul class="bars">
      <li v-for="point in points" :key="point.id">
        <RouterLink :to="{ name: 'result', params: { id: point.id } }" :aria-label="label(point)" :title="label(point)">
          <span :class="{ win: point.result === 'WIN' }" :style="{ height: `${(point.score / max) * 100}%` }" />
        </RouterLink>
      </li>
    </ul>
    <p class="legend muted small"><span class="key win" /> Vitória <span class="key" /> Outro resultado</p>
  </div>
</template>

<style scoped>
.chart { display: grid; grid-template-columns: auto 1fr; gap: .5rem .9rem; }
.scale { display: flex; flex-direction: column; justify-content: space-between; align-items: flex-end; height: 200px; font-size: .78rem; color: var(--silver-2); }
.bars { display: flex; align-items: stretch; gap: 4px; height: 200px; border-bottom: 1px solid var(--line-2); background: linear-gradient(var(--line), var(--line)) 0 0 / 100% 1px no-repeat, linear-gradient(var(--line), var(--line)) 0 50% / 100% 1px no-repeat; }
.bars li { flex: 1; max-width: 56px; }
.bars a { display: flex; align-items: flex-end; height: 100%; }
.bars a span { width: 100%; min-height: 3px; border: 1px solid var(--silver-2); border-bottom: 0; border-radius: 2px 2px 0 0; transform-origin: bottom; animation: grow .5s var(--ease); transition: background var(--fast), border-color var(--fast); }
.bars a span.win { background: var(--silver); border-color: var(--silver); }
.bars a:hover span, .bars a:focus-visible span { background: var(--ember); border-color: var(--ember); }
.legend { grid-column: 2; display: flex; align-items: center; gap: .5rem; }
.key { width: 11px; height: 11px; border: 1px solid var(--silver-2); border-radius: 2px; margin-left: .5rem; }
.key.win { background: var(--silver); margin: 0; }
@keyframes grow { from { transform: scaleY(0); } }
</style>
