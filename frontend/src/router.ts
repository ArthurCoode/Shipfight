import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from './stores/auth'

declare module 'vue-router' {
  interface RouteMeta {
    /** Acessível sem sessão. */
    public?: boolean
    /** Sem o menu da plataforma (landing, entrada). */
    bare?: boolean
    title: string
  }
}

export const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', name: 'landing', component: () => import('./views/LandingView.vue'), meta: { public: true, bare: true, title: 'Competição de construção de software' } },
    { path: '/entrar', name: 'login', component: () => import('./views/LoginView.vue'), meta: { public: true, bare: true, title: 'Entrar' } },
    { path: '/painel', name: 'dashboard', component: () => import('./views/DashboardView.vue'), meta: { title: 'Painel' } },
    { path: '/jogar', name: 'play', component: () => import('./views/PlayView.vue'), meta: { title: 'Jogar' } },
    { path: '/rating', name: 'rating', component: () => import('./views/RatingView.vue'), meta: { title: 'Rating' } },
    { path: '/partidas', name: 'history', component: () => import('./views/HistoryView.vue'), meta: { title: 'Partidas' } },
    { path: '/partidas/:id', name: 'match', component: () => import('./views/MatchView.vue'), props: true, meta: { title: 'Partida' } },
    { path: '/partidas/:id/resultado', name: 'result', component: () => import('./views/ResultView.vue'), props: true, meta: { title: 'Resultado' } },
    { path: '/conta', name: 'account', component: () => import('./views/AccountView.vue'), meta: { title: 'Conta' } },
    { path: '/redefinir-senha', name: 'reset', component: () => import('./views/ResetPasswordView.vue'), meta: { public: true, bare: true, title: 'Redefinir senha' } },
    { path: '/privacidade', name: 'privacy', component: () => import('./views/PrivacyView.vue'), meta: { public: true, bare: true, title: 'Privacidade' } },
    { path: '/convite/:code', name: 'invite', component: () => import('./views/InviteView.vue'), props: true, meta: { title: 'Convite' } },
    { path: '/:rest(.*)*', name: 'missing', component: () => import('./views/NotFoundView.vue'), meta: { public: true, bare: true, title: 'Página não encontrada' } },
  ],
  scrollBehavior: (to, _from, saved) => saved ?? (to.hash && to.name !== 'reset' ? { el: to.hash } : { top: 0 }),
})

// Sem sessão, toda tela interna manda para /entrar. A API também barra (401):
// isto é só para a experiência, a segurança está no servidor.
router.beforeEach(async (to) => {
  const auth = useAuthStore()
  if (to.name === 'landing') {
    if (!auth.loaded) void auth.load().catch(() => undefined) // a landing não espera a API
    return true
  }
  if (!auth.loaded) {
    try {
      await auth.load()
    } catch {
      // API fora do ar: a landing continua no ar, e as telas internas pedem login.
    }
  }
  if (!to.meta.public && !auth.user) {
    return { name: 'login', query: { voltar: to.fullPath } }
  }
  if (to.name === 'login' && auth.user) {
    return { name: 'dashboard' }
  }
  return true
})

router.afterEach((to) => {
  document.title = `${to.meta.title} · Shipfight`
})
