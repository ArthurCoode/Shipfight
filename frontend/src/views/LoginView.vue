<script setup lang="ts">
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError } from '../api/http'
import { useAuthStore } from '../stores/auth'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()

const mode = ref<'login' | 'register'>('login')
const email = ref('')
const displayName = ref('')
const password = ref('')
const loading = ref(false)
const error = ref<string | null>(null)

const messages: Record<string, string> = {
  INVALID_CREDENTIALS: 'E-mail ou senha inválidos.',
  EMAIL_TAKEN: 'Já existe uma conta com este e-mail.',
  VALIDATION_FAILED: 'Confira os campos: a senha precisa de pelo menos 8 caracteres.',
}

async function submit() {
  loading.value = true
  error.value = null
  try {
    if (mode.value === 'login') {
      await auth.login(email.value, password.value)
    } else {
      await auth.register(email.value, displayName.value, password.value)
    }
    const back = typeof route.query.voltar === 'string' ? route.query.voltar : '/'
    await router.push(back)
  } catch (e) {
    error.value = e instanceof ApiError ? (messages[e.code] ?? e.message) : 'Não foi possível falar com o servidor.'
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <section class="panel stack" style="max-width: 420px; margin: 3rem auto">
    <div>
      <h1>{{ mode === 'login' ? 'Entrar' : 'Criar conta' }}</h1>
      <p class="muted small">Duelos curtos de programação, avaliados por testes ocultos num sandbox isolado.</p>
    </div>
    <form class="stack" @submit.prevent="submit">
      <label>E-mail <input v-model="email" type="email" autocomplete="email" required /></label>
      <label v-if="mode === 'register'">Nome de exibição <input v-model="displayName" maxlength="60" required /></label>
      <label>
        Senha
        <input v-model="password" type="password" minlength="8" required
               :autocomplete="mode === 'login' ? 'current-password' : 'new-password'" />
      </label>
      <p v-if="error" class="error" role="alert">{{ error }}</p>
      <button class="primary" type="submit" :disabled="loading">
        {{ loading ? 'Aguarde…' : mode === 'login' ? 'Entrar' : 'Criar conta e entrar' }}
      </button>
    </form>
    <button type="button" @click="mode = mode === 'login' ? 'register' : 'login'; error = null">
      {{ mode === 'login' ? 'Ainda não tenho conta' : 'Já tenho conta' }}
    </button>
  </section>
</template>
