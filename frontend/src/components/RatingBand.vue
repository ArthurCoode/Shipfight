<script setup lang="ts">
import { computed } from 'vue'

// A nota e a incerteza na mesma régua: a faixa é nota ± 2 desvios (onde o Glicko-2 tem ~95% de confiança).
const props = withDefaults(defineProps<{ rating: number; deviation: number; min?: number; max?: number }>(), { min: 600, max: 2400 })
const at = (value: number) => Math.min(100, Math.max(0, ((value - props.min) / (props.max - props.min)) * 100))
const low = computed(() => Math.round(props.rating - 2 * props.deviation))
const high = computed(() => Math.round(props.rating + 2 * props.deviation))
</script>

<template>
  <div class="band" role="img" :aria-label="`Nota ${Math.round(rating)}, provavelmente entre ${low} e ${high}`">
    <div class="track"><span class="range" :style="{ left: `${at(low)}%`, width: `${at(high) - at(low)}%` }" /><span class="point" :style="{ left: `${at(rating)}%` }" /></div>
    <div class="ends num"><span :style="{ left: `${at(low)}%` }">{{ low }}</span><span :style="{ left: `${at(high)}%` }">{{ high }}</span></div>
  </div>
</template>

<style scoped>
.track { position: relative; height: 28px; background: repeating-linear-gradient(90deg, var(--line-2) 0 1px, transparent 1px 5%); border-bottom: 1px solid var(--line-2); }
.range { position: absolute; bottom: 0; height: 12px; background: #d5d7dc40; transition: left .6s var(--ease), width .6s var(--ease); }
.point { position: absolute; bottom: 0; width: 5px; height: 28px; margin-left: -2px; background: var(--ember); transform: skewX(-20deg); transition: left .6s var(--ease); }
.ends { position: relative; height: 1.4rem; margin-top: .35rem; font-size: .8125rem; color: var(--silver-2); }
.ends span { position: absolute; transition: left .6s var(--ease); } .ends span:last-child { transform: translateX(-100%); }
</style>
