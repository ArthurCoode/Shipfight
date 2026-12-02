<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '../api/http'
import AppIcon from '../components/ui/AppIcon.vue'
import { explain } from '../lib/labels'
import { useArenaStore } from '../stores/arena'
import { useAuthStore } from '../stores/auth'

const auth = useAuthStore()
const arena = useArenaStore()
const router = useRouter()

const current = ref('')
const next = ref('')
const changing = ref(false)
const changed = ref(false)
const changeError = ref<string | null>(null)

const confirmText = ref('')
const deletePassword = ref('')
const deleting = ref(false)
const deleteError = ref<string | null>(null)

async function change() {
  changing.value = true
  changed.value = false
  changeError.value = null
  try {
    await api.post('/api/me/password', { current: current.value, password: next.value })
    current.value = ''
    next.value = ''
    changed.value = true
  } catch (e) {
    changeError.value = explain(e)
  } finally {
    changing.value = false
  }
}

async function remove() {
  deleting.value = true
  deleteError.value = null
  try {
    await api.delete('/api/me', { password: deletePassword.value })
    auth.user = null
    arena.clear()
    await router.replace({ name: 'landing' })
  } catch (e) {
    deleteError.value = explain(e)
  } finally {
    deleting.value = false
  }
}
</script>

<template>
  <div class="account">
    <header class="page-head">
      <div>
        <h1>Conta</h1>
        <p>{{ auth.user?.displayName }} · {{ auth.user?.email }}</p>
      </div>
    </header>

    <section class="panel">
      <h2>Trocar senha</h2>
      <p class="muted small">As outras sessões abertas, em outros navegadores, são encerradas. Esta continua.</p>
      <form class="stack" @submit.prevent="change">
        <label class="field">Senha atual <input v-model="current" class="input" type="password" autocomplete="current-password" required /></label>
        <label class="field">Nova senha <input v-model="next" class="input" type="password" autocomplete="new-password" minlength="8" required aria-describedby="nova-regra" />
          <span id="nova-regra" class="muted small">No mínimo 8 caracteres.</span></label>
        <p v-if="changeError" class="alert bad" role="alert"><AppIcon name="alert" /> {{ changeError }}</p>
        <p v-if="changed" class="alert ok" role="status"><AppIcon name="check" /> Senha trocada.</p>
        <button class="btn primary" type="submit" :disabled="changing">{{ changing ? 'Trocando…' : 'Trocar senha' }}</button>
      </form>
    </section>

    <section class="panel danger-zone">
      <h2>Excluir conta</h2>
      <p class="muted small">
        Apaga seu e-mail, seu nome e todo código que você enviou. Suas partidas ficam no histórico de quem jogou com você, como
        “Conta excluída”. Não dá para desfazer. Antes, termine ou desista das partidas em aberto.
      </p>
      <form class="stack" @submit.prevent="remove">
        <label class="field">Digite EXCLUIR para confirmar <input v-model="confirmText" class="input" autocomplete="off" required /></label>
        <label class="field">Sua senha <input v-model="deletePassword" class="input" type="password" autocomplete="current-password" required /></label>
        <p v-if="deleteError" class="alert bad" role="alert"><AppIcon name="alert" /> {{ deleteError }}</p>
        <button class="btn danger" type="submit" :disabled="deleting || confirmText.trim().toUpperCase() !== 'EXCLUIR'">
          {{ deleting ? 'Excluindo…' : 'Excluir minha conta' }}</button>
      </form>
    </section>

    <p class="muted small"><RouterLink class="link" :to="{ name: 'privacy' }">O que o Shipfight guarda sobre você</RouterLink></p>
  </div>
</template>

<style scoped>
.account { max-width: 640px; display: grid; gap: 1.25rem; }
.panel { display: grid; gap: .9rem; }
.panel form { margin-top: .25rem; }
.panel .btn { justify-self: start; }
.danger-zone { border-color: #f0756b40; }
</style>
