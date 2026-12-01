<script setup lang="ts">
import BrandMark from '../components/ui/BrandMark.vue'
</script>

<template>
  <main id="conteudo" class="missing" tabindex="-1">
    <BrandMark />
    <h1>Esta página não existe.</h1>
    <p class="muted">O endereço pode ter mudado ou sido digitado errado.</p>
    <RouterLink class="btn primary" to="/">Ir para o início</RouterLink>
  </main>
</template>

<style scoped>.missing { min-height: 100dvh; display: grid; place-content: center; justify-items: start; gap: 1rem; padding: var(--gutter); }</style>
