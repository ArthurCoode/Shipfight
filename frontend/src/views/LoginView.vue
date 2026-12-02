<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { api } from '../api/http'
import { useRoute, useRouter } from 'vue-router'
import AppIcon from '../components/ui/AppIcon.vue'
import BrandMark from '../components/ui/BrandMark.vue'
import { explain } from '../lib/labels'
import { useArenaStore } from '../stores/arena'
import { useAuthStore } from '../stores/auth'

const auth = useAuthStore()
const arena = useArenaStore()
const route = useRoute()
const router = useRouter()

const mode = ref<'login' | 'register'>(route.query.modo === 'cadastro' ? 'register' : 'login')
const email = ref('')
const displayName = ref('')
const password = ref('')
const visible = ref(false)
const inviteCode = ref(typeof route.query.convite === 'string' ? route.query.convite : '')
const inviteOnly = ref(false)
const forgot = ref(false)
onMounted(() => api.get<{ inviteOnly: boolean }>('/api/auth/config').then((c) => { inviteOnly.value = c.inviteOnly }).catch(() => undefined))
const loading = ref(false)
const error = ref<string | null>(null)
const invited = computed(() => String(route.query.voltar ?? '').startsWith('/convite/'))

function toggle() {
  mode.value = mode.value === 'login' ? 'register' : 'login'
  error.value = null
}

async function submit() {
  loading.value = true
  error.value = null
  try {
    if (mode.value === 'login') {
      await auth.login(email.value, password.value)
    } else {
      await auth.register(email.value, displayName.value, password.value, inviteOnly.value ? inviteCode.value : undefined)
    }
    arena.clear()
    await router.push(typeof route.query.voltar === 'string' ? route.query.voltar : { name: 'dashboard' })
  } catch (e) {
    error.value = explain(e)
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="auth">
    <aside>
      <RouterLink to="/" aria-label="Shipfight, página inicial"><BrandMark /></RouterLink>
      <p class="line">Três rodadas.<br />Um projeto.<br /><em>O mesmo relógio.</em></p>
      <svg class="strike" viewBox="0 0 400 500" preserveAspectRatio="xMaxYMax slice" aria-hidden="true">
        <path d="M250 0h150L130 500H-20z" fill="#1e2127" /><path d="M330 140h62L196 500h-62z" fill="#ff6b24" />
      </svg>
    </aside>
    <main id="conteudo" tabindex="-1">
      <div class="box">
        <RouterLink to="/" class="mobile-brand" aria-label="Shipfight, página inicial"><BrandMark /></RouterLink>
        <div>
          <h1>{{ mode === 'login' ? 'Entrar' : 'Criar conta' }}</h1>
          <p class="muted">{{ invited ? 'Você recebeu um desafio. Entre na sua conta para aceitar.' : mode === 'login' ? 'Continue de onde parou.' : 'Leva menos de um minuto.' }}</p>
        </div>
        <form class="stack" :aria-busy="loading" @submit.prevent="submit">
          <label class="field">E-mail <input v-model="email" class="input" type="email" autocomplete="email" required /></label>
          <label v-if="mode === 'register' && inviteOnly" class="field">Código do convite
            <input v-model="inviteCode" class="input" autocomplete="off" spellcheck="false" required aria-describedby="convite-ajuda" />
            <span id="convite-ajuda" class="muted small">O Shipfight está em beta fechado. O código vale para uma conta.</span>
          </label>
          <label v-if="mode === 'register'" class="field">Nome de exibição <input v-model="displayName" class="input" maxlength="60" autocomplete="nickname" required /></label>
          <div class="field">
            <label for="senha">Senha</label>
            <span class="secret">
              <input id="senha" v-model="password" class="input" :type="visible ? 'text' : 'password'" minlength="8" required
                     :aria-describedby="mode === 'register' ? 'regra' : undefined"
                     :autocomplete="mode === 'login' ? 'current-password' : 'new-password'" />
              <button type="button" class="btn quiet sm" :aria-pressed="visible" aria-label="Mostrar senha" @click="visible = !visible">{{ visible ? 'Ocultar' : 'Mostrar' }}</button>
            </span>
            <span v-if="mode === 'register'" id="regra" class="muted small">No mínimo 8 caracteres.</span>
          </div>
          <p v-if="error" class="alert bad" role="alert"><AppIcon name="alert" /> {{ error }}</p>
          <button class="btn primary lg block" type="submit" :disabled="loading">
            <AppIcon v-if="loading" name="spinner" class="spin" />
            {{ loading ? 'Aguarde…' : mode === 'login' ? 'Entrar' : 'Criar conta e entrar' }}
          </button>
        </form>
        <div class="row links">
          <button type="button" class="btn quiet" @click="toggle">{{ mode === 'login' ? 'Ainda não tenho conta' : 'Já tenho conta' }}</button>
          <button v-if="mode === 'login'" type="button" class="btn quiet" :aria-expanded="forgot" @click="forgot = !forgot">Esqueci a senha</button>
        </div>
        <p v-if="forgot" class="alert warn" role="status"><AppIcon name="info" />
          <span>Durante o beta, a redefinição é feita pelo organizador: peça a ele um link. O link vale uma vez, por 1 hora.</span></p>
        <p v-if="mode === 'register'" class="muted small">Ao criar a conta, você concorda com o que está em <RouterLink class="link" :to="{ name: 'privacy' }">Privacidade</RouterLink>.</p>
      </div>
    </main>
  </div>
</template>

<style scoped>
.auth { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1.1fr); min-height: 100dvh; }
aside { position: relative; overflow: hidden; display: flex; flex-direction: column; gap: clamp(2rem, 7vh, 4.5rem); padding: 2rem; background: var(--deep); border-right: 1px solid var(--line); }
aside > * { position: relative; z-index: 1; }
aside a { width: fit-content; }
.strike { position: absolute; z-index: 0; inset: 0; width: 100%; height: 100%; }
.line { font: 800 clamp(2rem, 3.6vw, 3.25rem)/1.05 var(--display); letter-spacing: -.04em; color: var(--white); }
.line em { font-style: normal; color: var(--silver-2); }
main { display: grid; place-items: center; padding: 2rem var(--gutter); }
.box { width: min(420px, 100%); display: grid; gap: 1.75rem; }
.box h1 { margin-bottom: .35rem; }
.secret { position: relative; display: block; }
.secret .input { padding-right: 6rem; }
.secret .btn { position: absolute; right: 2px; top: 2px; min-height: 44px; }
.mobile-brand { display: none; }
.links { justify-content: space-between; }
@media (max-width: 860px) {
  .auth { grid-template-columns: 1fr; }
  aside { display: none; }
  .mobile-brand { display: block; width: fit-content; }
}
</style>
