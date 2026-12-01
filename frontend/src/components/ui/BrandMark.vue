<script setup lang="ts">
// A marca: dois golpes em sentidos opostos que se encontram. É também o "//" de um comentário.
withDefaults(defineProps<{ size?: number; word?: boolean }>(), { size: 26, word: true })
</script>

<template>
  <span class="brand">
    <svg :width="size" :height="size" viewBox="0 0 32 32" aria-hidden="true">
      <path d="M17 2h9L15 19H6z" fill="#ff6b24" />
      <path d="M17 13h9L15 30H6z" fill="#d5d7dc" />
    </svg>
    <span v-if="word">Shipfight</span>
  </span>
</template>

<style scoped>
.brand { display: inline-flex; align-items: center; gap: .55rem; font: 800 1.125rem/1 var(--display); letter-spacing: -.03em; color: var(--white); }
</style>
