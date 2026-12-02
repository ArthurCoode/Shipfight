<script setup lang="ts">
// A marca: dois lados que avançam um contra o outro, com o ponto de encontro no meio (o duelo).
// Arquivos oficiais em /brand, recortados das artes originais; versão para fundo escuro.
const props = withDefaults(defineProps<{ size?: number; word?: boolean }>(), { size: 26, word: true })

// Proporções dos PNGs recortados: horizontal 1413×240 e símbolo 482×350.
const fullWidth = Math.round((props.size * 1413) / 240)
const markWidth = Math.round((props.size * 482) / 350)
</script>

<template>
  <span class="brand">
    <img v-if="word" class="full" src="/brand/horizontal-escuro.png" alt="Shipfight" :width="fullWidth" :height="size" decoding="async" />
    <img class="mark" :class="{ solo: !word }" src="/brand/simbolo-escuro.png" :alt="word ? '' : 'Shipfight'" :width="markWidth" :height="size" decoding="async" />
  </span>
</template>

<style scoped>
.brand { display: inline-flex; align-items: center; line-height: 0; }
img { display: block; max-width: none; }
/* O símbolo sozinho só aparece quando pedido (word=false) ou quando a barra lateral encolhe. */
.mark:not(.solo) { display: none; }
</style>
