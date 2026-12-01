<script setup lang="ts">
import { computed } from 'vue'

/**
 * A faixa do confronto. É um desenho do ESTADO que o servidor informou, nunca um palpite:
 *  - creating / searching: do seu lado sai um pulso que percorre a faixa até a vaga vazia;
 *  - found: só depois que o servidor diz quem é o adversário, o lado dele se preenche;
 *  - ready: os dois lados se encontram no centro.
 */
export type VersusState = 'idle' | 'creating' | 'searching' | 'found' | 'ready'
const props = defineProps<{ state: VersusState; me: string; rival: string | null; meReady?: boolean; rivalReady?: boolean }>()
const TICKS = 41
const ticks = Array.from({ length: TICKS }, (_, i) => i)
const middle = (TICKS - 1) / 2
const found = computed(() => props.state === 'found' || props.state === 'ready')
const moving = computed(() => props.state === 'creating' || props.state === 'searching')
const initial = (name: string | null) => name?.trim().charAt(0).toUpperCase() ?? ''
</script>

<template>
  <div class="versus" :class="[state, { found, moving }]">
    <div class="side me" :class="{ on: meReady }">
      <span class="badge">{{ initial(me) }}</span>
      <strong>{{ me }}</strong><small>Você</small>
    </div>
    <div class="track" aria-hidden="true">
      <span v-for="i in ticks" :key="i" class="tick" :class="{ left: i < middle, right: i > middle, mid: i === middle }"
            :style="{ '--i': i, '--from-end': TICKS - 1 - i }" />
    </div>
    <div class="side rival" :class="{ on: rivalReady, empty: !found }">
      <Transition name="swap" mode="out-in">
        <span :key="rival ?? ''" class="badge">{{ found ? initial(rival) : '?' }}</span>
      </Transition>
      <strong>{{ found ? rival : 'Adversário' }}</strong><small>{{ found ? 'Adversário' : 'Vaga aberta' }}</small>
    </div>
  </div>
</template>

<style scoped>
.versus { display: grid; grid-template-columns: minmax(96px, 150px) minmax(0, 1fr) minmax(96px, 150px); align-items: start; gap: clamp(.75rem, 3vw, 2rem); --b: clamp(64px, 9vw, 92px); }
.side { display: grid; justify-items: center; text-align: center; gap: .15rem; min-width: 0; }
.side strong { max-width: 100%; display: -webkit-box; -webkit-box-orient: vertical; -webkit-line-clamp: 2; overflow: hidden; overflow-wrap: anywhere; line-height: 1.25; color: var(--white); font-weight: 600; margin-top: .6rem; }
.side small { color: var(--silver-2); font-size: .8125rem; }
.badge { display: grid; place-items: center; width: var(--b); aspect-ratio: 1; font: 800 clamp(1.5rem, 3vw, 2.25rem) var(--display); color: var(--white); background: var(--raised); border: 1px solid var(--line-2); border-radius: var(--r); transform: skewX(-6deg); transition: border-color var(--mid), box-shadow var(--mid), color var(--mid); }
.me .badge { border-color: var(--ember); }
.side.on .badge { box-shadow: inset 0 -5px 0 var(--ember); }
.rival.on .badge { box-shadow: inset 0 -5px 0 var(--silver); }
.empty .badge { background: none; border-style: dashed; color: var(--silver-2); }
.empty strong { color: var(--silver-2); }
.found .rival .badge { border-color: var(--silver); }
.track { display: flex; align-items: center; justify-content: space-between; height: var(--b); overflow: hidden; }
.tick { width: 3px; height: 22px; background: var(--line-2); transform: skewX(-20deg); transition: background 300ms, height 300ms var(--ease); }
.tick.mid { height: 44px; width: 4px; }
.moving .tick { animation: sweep 2.2s cubic-bezier(.4, 0, .3, 1) infinite; animation-delay: calc(var(--i) * 34ms); }
.creating .tick { animation-duration: 1.2s; }
/* Achou: cada lado se preenche a partir da sua ponta, em direção ao centro. */
.found .tick.left { background: var(--ember); transition-delay: calc(var(--i) * 18ms); }
.found .tick.right { background: var(--silver); transition-delay: calc(var(--from-end) * 18ms); }
.found .tick.mid { background: var(--white); height: 60px; transition-delay: 400ms; }
.ready .tick { height: 34px; }
.ready .tick.mid { height: 64px; background: var(--ember); }
@keyframes sweep { 0%, 28%, 100% { background: var(--line-2); height: 22px; } 10% { background: var(--ember); height: 46px; } }
.swap-enter-active { transition: opacity 260ms, transform 260ms var(--ease); }
.swap-enter-from { opacity: 0; transform: skewX(-6deg) translateX(24px); }
@media (max-width: 560px) {
  .versus { grid-template-columns: 76px minmax(0, 1fr) 76px; gap: .6rem; }
  .tick:nth-child(even):not(.mid) { display: none; }
}
@media (prefers-reduced-motion: reduce) {
  .moving .tick { animation: none; }
  .moving .tick.left { background: #ff6b2480; }
}
</style>
