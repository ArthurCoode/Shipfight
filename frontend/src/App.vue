<script setup lang="ts">
import { useRouter } from 'vue-router'
import { useAuthStore } from './stores/auth'

const auth = useAuthStore()
const router = useRouter()

async function logout() {
  await auth.logout()
  await router.push({ name: 'login' })
}
</script>

<template>
  <header class="topbar">
    <RouterLink to="/" class="brand">⚔ Shipfight</RouterLink>
    <nav v-if="auth.user">
      <RouterLink to="/">Jogar</RouterLink>
      <RouterLink to="/partidas">Histórico</RouterLink>
      <span class="muted small">{{ auth.user.displayName }}</span>
      <button class="small" @click="logout">Sair</button>
    </nav>
  </header>
  <main class="container">
    <RouterView />
  </main>
</template>
