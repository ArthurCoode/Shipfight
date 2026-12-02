<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { explain } from '../lib/labels'
import { useArenaStore } from '../stores/arena'
import { useAuthStore } from '../stores/auth'
import AppIcon, { type IconName } from './ui/AppIcon.vue'
import BrandMark from './ui/BrandMark.vue'
import ReportDialog from './ReportDialog.vue'

const auth = useAuthStore()
const arena = useArenaStore()
const route = useRoute()
const router = useRouter()
const leaving = ref(false)
const reporting = ref(false)
const error = ref<string | null>(null)

const items: { name: string; label: string; icon: IconName; also?: string[] }[] = [
  { name: 'dashboard', label: 'Painel', icon: 'home' },
  { name: 'play', label: 'Jogar', icon: 'play', also: ['invite'] },
  { name: 'history', label: 'Partidas', icon: 'history', also: ['match', 'result'] },
  { name: 'rating', label: 'Rating', icon: 'rating' },
]
const current = (item: (typeof items)[number]) => route.name === item.name || !!item.also?.includes(String(route.name))
const initial = computed(() => auth.user?.displayName.trim().charAt(0).toUpperCase() ?? '')

onMounted(() => arena.load('history'))

async function logout() {
  leaving.value = true
  error.value = null
  try {
    await auth.logout()
    arena.clear()
    await router.push({ name: 'login' })
  } catch (e) {
    error.value = explain(e, 'Não foi possível sair. Tente de novo.')
  } finally {
    leaving.value = false
  }
}
</script>

<template>
  <div class="shell">
    <aside class="side">
      <RouterLink :to="{ name: 'dashboard' }" class="logo" aria-label="Shipfight, ir para o painel"><BrandMark /></RouterLink>
      <nav aria-label="Principal">
        <RouterLink v-for="item in items" :key="item.name" :to="{ name: item.name }" class="item" :class="{ on: current(item) }"
                    :aria-current="current(item) ? 'page' : undefined">
          <AppIcon :name="item.icon" :size="20" />
          <span>{{ item.label }}</span>
          <span v-if="item.name === 'history' && arena.active.length" class="count num">
            {{ arena.active.length }}<span class="sr-only"> em aberto</span>
          </span>
        </RouterLink>
      </nav>
      <button class="btn quiet report" type="button" @click="reporting = true"><AppIcon name="flag" /> <span>Relatar problema</span></button>
      <div class="me">
        <RouterLink :to="{ name: 'account' }" class="who" :class="{ on: route.name === 'account' }" aria-label="Sua conta">
          <span class="avatar" aria-hidden="true">{{ initial }}</span>
          <span class="name" :title="auth.user?.displayName">{{ auth.user?.displayName }}</span>
        </RouterLink>
        <button class="btn quiet exit" type="button" :disabled="leaving" aria-label="Sair da conta" @click="logout"><AppIcon name="out" /></button>
      </div>
      <p v-if="error" class="small error" role="alert">{{ error }}</p>
    </aside>
    <main id="conteudo" tabindex="-1"><slot /></main>
    <ReportDialog :open="reporting" @close="reporting = false" />
  </div>
</template>

<style scoped>
.shell { display: grid; grid-template-columns: 232px minmax(0, 1fr); min-height: 100dvh; }
.side { position: sticky; top: 0; height: 100dvh; display: flex; flex-direction: column; gap: 2rem; padding: 1.5rem 1rem 1rem; border-right: 1px solid var(--line); }
.logo { padding: 0 .65rem; width: fit-content; }
nav { display: grid; gap: .2rem; }
.item { position: relative; display: flex; align-items: center; gap: .8rem; min-height: 46px; padding: 0 .75rem; border-radius: var(--r); color: var(--silver-2); font-weight: 500; transition: color var(--fast), background var(--fast); }
.item:hover { color: var(--white); background: #d5d7dc0a; }
.item.on { color: var(--white); background: var(--deep); }
.item::before { content: ""; position: absolute; left: 0; top: 12px; bottom: 12px; width: 3px; background: var(--ember); transform: scaleY(0) skewY(-20deg); transition: transform var(--mid) var(--ease); }
.item.on::before { transform: scaleY(1) skewY(-20deg); }
.count { margin-left: auto; min-width: 22px; padding: 0 .35rem; text-align: center; font-size: .8rem; line-height: 22px; color: var(--night); background: var(--ember); border-radius: 3px; }
.report { margin-top: auto; justify-content: flex-start; gap: .8rem; color: var(--silver-2); padding-inline: .75rem; }
.who { flex: 1; min-width: 0; display: flex; align-items: center; gap: .7rem; border-radius: var(--r); }
.who:hover .name, .who.on .name { color: var(--white); }
.me { display: flex; align-items: center; gap: .7rem; padding-top: 1rem; border-top: 1px solid var(--line); }
.avatar { flex: none; display: grid; place-items: center; width: 34px; height: 34px; font: 700 .9rem var(--display); color: var(--white); background: var(--raised); border-radius: var(--r); }
.name { flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: .9375rem; }
.exit { padding: 0; width: 44px; }
.error { color: var(--bad); }
main { width: 100%; max-width: calc(var(--wrap) + 2 * var(--gutter)); padding: clamp(1.5rem, 3.5vw, 2.75rem) var(--gutter) 4rem; }

@media (max-width: 1100px) and (min-width: 721px) {
  .shell { grid-template-columns: 76px minmax(0, 1fr); }
  .side { padding-inline: .75rem; align-items: center; }
  .logo :deep(.full), .name, .report span { display: none; }
  .logo :deep(.mark) { display: block; }
  .report { padding: 0; width: 52px; justify-content: center; }
  .logo { padding: 0; }
  .item { width: 52px; justify-content: center; padding: 0; }
  .item > span:not(.count) { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
  .count { position: absolute; top: 3px; right: 2px; min-width: 17px; line-height: 17px; font-size: .7rem; padding: 0; }
  .me { flex-direction: column; }
}
@media (max-width: 720px) {
  .shell { display: block; }
  .side { position: static; height: auto; flex-direction: row; flex-wrap: wrap; align-items: center; gap: .5rem; padding: .5rem var(--gutter); border-right: 0; border-bottom: 1px solid var(--line); }
  .logo { padding: .6rem 0; }
  .report { margin: 0 0 0 auto; padding: 0; width: 44px; justify-content: center; }
  .report span { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
  .me { margin: 0; padding: 0; border: 0; }
  .name { max-width: 26vw; font-size: .875rem; color: var(--silver-2); }
  .avatar { display: none; }
  nav { position: fixed; z-index: 20; left: 0; right: 0; bottom: 0; grid-template-columns: repeat(4, 1fr); gap: 0; background: var(--deep); border-top: 1px solid var(--line-2); padding-bottom: env(safe-area-inset-bottom); }
  .item { flex-direction: column; justify-content: center; gap: .2rem; min-height: 60px; padding: 0; font-size: .75rem; border-radius: 0; }
  .item.on { color: var(--ember); background: none; }
  .item::before { left: 50%; top: 0; bottom: auto; width: 36px; height: 3px; margin-left: -18px; transform: scaleX(0); }
  .item.on::before { transform: scaleX(1); }
  .count { position: absolute; top: 5px; left: calc(50% + 8px); min-width: 17px; line-height: 17px; font-size: .7rem; padding: 0; }
  main { padding-bottom: 7rem; }
}
</style>
