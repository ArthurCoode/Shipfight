<script setup lang="ts">
import { computed, toRef, watch } from 'vue'
import type { DailyInfo } from '../api/types'
import type { ServerClock } from '../lib/serverClock'
import { useServerNow } from '../lib/useServerNow'

const props = defineProps<{ info: DailyInfo; clock: ServerClock }>()
const emit = defineEmits<{ over: [] }>()
const now = useServerNow(toRef(props, 'clock'))
const left = computed(() => Math.max(0, Date.parse(props.info.renewsAt) - now.value))
const label = computed(() => {
  const total = Math.ceil(left.value / 1000)
  const two = (n: number) => String(n).padStart(2, '0')
  return `${two(Math.floor(total / 3600))}:${two(Math.floor(total / 60) % 60)}:${two(total % 60)}`
})
// Uma vez por virada: recarregar em laço gastaria a cota de requisições.
watch(() => left.value === 0, (over) => { if (over) emit('over') })
</script>

<template>
  <span v-if="info.day" class="countdown"><span>Novos em</span> <time class="num" role="timer" aria-live="off">{{ label }}</time></span>
</template>

<style scoped>
.countdown { font: 400 .875rem var(--body); color: var(--silver-2); }
.num { color: var(--silver); }
</style>
