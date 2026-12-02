<script setup lang="ts">
// Ícones próprios, traço único. Sempre decorativos: o texto ao lado é quem nomeia a ação.
const paths = {
  home: 'M3 11l9-7 9 7M5 10v10h14V10M10 20v-6h4v6',
  play: 'M7 4l13 8-13 8z',
  history: 'M4 12a8 8 0 1 0 3-6.2M4 4v5h5M12 8v4l3 2',
  rating: 'M4 20V12M10 20V6M16 20v-9M22 20H2M20 4l-3 3',
  out: 'M14 4h5v16h-5M4 12h11M11 8l4 4-4 4',
  arrow: 'M4 12h16M14 6l6 6-6 6',
  check: 'M4 12.5l5 5L20 6.5',
  x: 'M5 5l14 14M19 5L5 19',
  alert: 'M12 3l10 18H2zM12 10v5M12 17.5v.5',
  info: 'M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18M12 11v5M12 7.5v.5',
  clock: 'M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18M12 7v5l3 2',
  upload: 'M12 16V4M7 9l5-5 5 5M4 16v4h16v-4',
  download: 'M12 4v12M7 11l5 5 5-5M4 16v4h16v-4',
  copy: 'M9 9h11v11H9zM5 15H4V4h11v1',
  flag: 'M5 21V4M5 4h13l-3 4 3 4H5',
  menu: 'M4 7h16M4 12h16M4 17h16',
  loop: 'M4 12a8 8 0 0 1 14-5l2 2M20 4v5h-5M20 12a8 8 0 0 1-14 5l-2-2M4 20v-5h5',
  bulb: 'M9 18h6M10 21h4M8 14a6 6 0 1 1 8 0c-.7.7-1 1.500-1 2H9c0-.5-.3-1.300-1-2',
  ghost: 'M5 21V11a7 7 0 0 1 14 0v10l-3.500-2.500L12 21l-3.500-2.500zM9.500 11v.5M14.500 11v.5',
  duel: 'M4 4l14 14M20 4L6 18M15 20l5-5M4 15l5 5',
  lock: 'M6 11h12v9H6zM8 11V8a4 4 0 0 1 8 0v3',
  spinner: 'M12 3a9 9 0 1 1-9 9',
} as const

export type IconName = keyof typeof paths
withDefaults(defineProps<{ name: IconName; size?: number }>(), { size: 18 })
</script>

<template>
  <svg class="icon" :width="size" :height="size" viewBox="0 0 24 24" fill="none" stroke="currentColor"
       stroke-width="1.75" stroke-linecap="square" aria-hidden="true"><path :d="paths[name]" /></svg>
</template>

<style scoped>.icon { flex: none; }</style>
