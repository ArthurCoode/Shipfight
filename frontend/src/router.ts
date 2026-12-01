import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from './stores/auth'

export const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', name: 'lobby', component: () => import('./views/LobbyView.vue') },
    { path: '/entrar', name: 'login', component: () => import('./views/LoginView.vue'), meta: { public: true } },
    { path: '/convite/:code', name: 'invite', component: () => import('./views/InviteView.vue'), props: true },
    { path: '/partidas', name: 'history', component: () => import('./views/HistoryView.vue') },
    { path: '/partidas/:id', name: 'match', component: () => import('./views/MatchView.vue'), props: true },
    { path: '/partidas/:id/resultado', name: 'result', component: () => import('./views/ResultView.vue'), props: true },
  ],
})

// Sem sessão, toda tela (menos o login) manda para /entrar. A API também barra (401):
// isto é só para a experiência, a segurança está no servidor.
router.beforeEach(async (to) => {
  const auth = useAuthStore()
  if (!auth.loaded) {
    await auth.load()
  }
  if (!to.meta.public && !auth.user) {
    return { name: 'login', query: { voltar: to.fullPath } }
  }
  return true
})
