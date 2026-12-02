<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { api } from '../api/http'
import AppIcon from '../components/ui/AppIcon.vue'
import BrandMark from '../components/ui/BrandMark.vue'
import { explain } from '../lib/labels'
import { useAuthStore } from '../stores/auth'

const auth = useAuthStore()
// O token vem depois do "#" (deploy/admin.sh): o navegador não o manda ao servidor, então não
// aparece em log nem no Referer. Lido uma vez e apagado da barra de endereço.
const token = ref('')
const password = ref('')
const loading = ref(false)
const done = ref(false)
const error = ref<string | null>(null)

onMounted(() => {
  token.value = decodeURIComponent(window.location.hash.slice(1))
  history.replaceState(history.state, '', window.location.pathname)
})

async function submit() {
  loading.value = true
  error.value = null
  try {
    await api.post('/api/auth/password-reset', { token: token.value, password: password.value })
    auth.user = null // as sessões abertas caíram junto
    done.value = true
  } catch (e) {
    error.value = explain(e)
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <main id="conteudo" class="reset" tabindex="-1">
    <div class="box">
      <RouterLink to="/" aria-label="Shipfight, página inicial"><BrandMark /></RouterLink>
      <h1>Redefinir senha</h1>
      <template v-if="done">
        <p class="alert ok" role="status"><AppIcon name="check" /> Senha trocada. As sessões abertas foram encerradas.</p>
        <RouterLink class="btn primary lg block" :to="{ name: 'login' }">Entrar</RouterLink>
      </template>
      <p v-else-if="!token" class="alert bad" role="alert"><AppIcon name="alert" /> Este endereço não traz o código de redefinição. Abra o link completo que o organizador enviou.</p>
      <form v-else class="stack" @submit.prevent="submit">
        <label class="field">Nova senha
          <input v-model="password" class="input" type="password" autocomplete="new-password" minlength="8" required aria-describedby="regra" />
          <span id="regra" class="muted small">No mínimo 8 caracteres. O link vale uma vez.</span>
        </label>
        <p v-if="error" class="alert bad" role="alert"><AppIcon name="alert" /> {{ error }}</p>
        <button class="btn primary lg block" type="submit" :disabled="loading">{{ loading ? 'Aguarde…' : 'Trocar senha' }}</button>
      </form>
    </div>
  </main>
</template>

<style scoped>
.reset { display: grid; place-items: center; min-height: 100dvh; padding: 2rem var(--gutter); }
.box { width: min(420px, 100%); display: grid; gap: 1.5rem; }
.box > a { width: fit-content; }
</style>
