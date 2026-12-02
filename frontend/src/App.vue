<script setup lang="ts">
import { nextTick, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import AppShell from './components/AppShell.vue'

const route = useRoute()
const announced = ref('')

// Troca de tela: anuncia ao leitor de tela e leva o foco ao conteúdo (menos na primeira carga).
watch(() => route.name, async (name, previous) => {
  if (!name || !previous) return
  await nextTick()
  announced.value = document.title
  document.getElementById('conteudo')?.focus({ preventScroll: true })
})
</script>

<template>
  <a class="skip" href="#conteudo">Pular para o conteúdo</a>
  <div class="sr-only" aria-live="polite">{{ announced }}</div>
  <RouterView v-slot="{ Component, route: current }">
    <template v-if="Component">
      <component :is="Component" v-if="current.meta.bare" />
      <AppShell v-else>
        <Transition name="page" mode="out-in">
          <component :is="Component" :key="current.path" />
        </Transition>
      </AppShell>
    </template>
  </RouterView>
</template>
