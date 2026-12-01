<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api } from '../api/http'
import type { MatchMode, Tier } from '../api/types'
import VersusTrack from '../components/VersusTrack.vue'
import AppIcon, { type IconName } from '../components/ui/AppIcon.vue'
import EmptyState from '../components/ui/EmptyState.vue'
import ErrorState from '../components/ui/ErrorState.vue'
import { explain, languageLabel } from '../lib/labels'
import { useArenaStore } from '../stores/arena'
import { useAuthStore } from '../stores/auth'

const arena = useArenaStore()
const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const mode = ref<MatchMode>(route.query.modo === 'duelo' ? 'DUEL' : 'SOLO_GHOST')
const tier = ref<Tier>('JUNIOR')
const language = ref('')
const kitId = ref('')
const creating = ref(false)
const error = ref<string | null>(null)
const invite = ref('')
const inviteError = ref<string | null>(null)

onMounted(() => arena.load('kits'))

const modes: { value: MatchMode; icon: IconName; label: string; text: string }[] = [
  { value: 'SOLO_GHOST', icon: 'ghost', label: 'Contra fantasma', text: 'Enfrente a gravação de uma partida. Começa quando você quiser.' },
  { value: 'DUEL', icon: 'duel', label: 'Duelo 1v1', text: 'Abra uma sala, envie o convite e jogue ao vivo.' },
]
// A faixa não muda o desafio: muda o ritmo do fantasma e o grupo de rating.
const tiers: { value: Tier; label: string; text: string }[] = [
  { value: 'JUNIOR', label: 'Júnior', text: 'Fantasma de referência usa 90% do tempo' },
  { value: 'PLENO', label: 'Pleno', text: 'Fantasma de referência usa 75% do tempo' },
  { value: 'SENIOR', label: 'Sênior', text: 'Fantasma de referência usa 60% do tempo' },
]
const languages = computed(() => [...new Set((arena.kits ?? []).map((kit) => kit.language))])
const options = computed(() => (arena.kits ?? []).filter((kit) => kit.language === language.value))
const kit = computed(() => options.value.find((k) => k.id === kitId.value) ?? null)
const minutes = computed(() => Math.round((kit.value?.rounds ?? []).reduce((sum, r) => sum + r.durationSeconds, 0) / 60))

watch(() => arena.kits, (kits) => {
  const wanted = kits?.find((k) => k.id === route.query.desafio) ?? kits?.[0]
  if (wanted && !kitId.value) {
    language.value = wanted.language
    kitId.value = wanted.id
  }
}, { immediate: true })
watch(language, () => {
  if (!kit.value) kitId.value = options.value[0]?.id ?? ''
})

async function find() {
  if (!kit.value) return
  creating.value = true
  error.value = null
  try {
    const { matchId } = await api.post<{ matchId: string }>('/api/matches', { kitId: kit.value.id, tier: tier.value, mode: mode.value })
    arena.stale()
    await router.push({ name: 'match', params: { id: matchId } })
  } catch (e) {
    error.value = explain(e, 'Não foi possível criar a partida.')
  } finally {
    creating.value = false
  }
}

/** Aceita o link inteiro ou só o código. */
function openInvite() {
  const code = invite.value.trim().replace(/[?#].*$/, '').replace(/\/+$/, '').split('/').pop() ?? ''
  if (!/^[\w-]{22}$/.test(code)) {
    inviteError.value = 'Cole o link de convite completo ou o código de 22 caracteres.'
    return
  }
  void router.push({ name: 'invite', params: { code } })
}
</script>

<template>
  <div>
    <header class="page-head"><div><h1>Encontrar partida</h1><p>Monte o confronto. O cronômetro só começa quando você confirmar na próxima tela.</p></div></header>

    <ErrorState v-if="arena.errors.kits" :text="arena.errors.kits" @retry="arena.load('kits', true)" />
    <div v-else-if="!arena.kits" class="skeleton" style="height: 480px" />
    <EmptyState v-else-if="!arena.kits.length" icon="info" title="Nenhum desafio publicado" text="Volte mais tarde: sem desafio não há partida." />
    <form v-else class="lobby" @submit.prevent="find">
      <div class="choices">
        <fieldset class="options two">
          <legend>Modalidade</legend>
          <label v-for="m in modes" :key="m.value" class="option mode">
            <input v-model="mode" type="radio" name="mode" :value="m.value" :disabled="creating" />
            <span><AppIcon :name="m.icon" :size="26" /><strong>{{ m.label }}</strong><small>{{ m.text }}</small></span>
          </label>
        </fieldset>
        <fieldset class="options auto">
          <legend>Linguagem</legend>
          <label v-for="l in languages" :key="l" class="option">
            <input v-model="language" type="radio" name="language" :value="l" :disabled="creating" /><span><strong>{{ languageLabel(l) }}</strong></span>
          </label>
        </fieldset>
        <fieldset class="options three">
          <legend>Faixa</legend>
          <label v-for="t in tiers" :key="t.value" class="option">
            <input v-model="tier" type="radio" name="tier" :value="t.value" :disabled="creating" /><span><strong>{{ t.label }}</strong><small>{{ t.text }}</small></span>
          </label>
          <p class="muted small hint">O desafio é o mesmo em todas as faixas. A faixa define o ritmo do fantasma e o grupo de rating.</p>
        </fieldset>
        <fieldset class="options">
          <legend>Desafio</legend>
          <label v-for="k in options" :key="k.id" class="option">
            <input v-model="kitId" type="radio" name="kit" :value="k.id" :disabled="creating" />
            <span><strong>{{ k.title }}</strong><small>{{ k.rounds.map((r) => r.title).join(' · ') }}</small></span>
          </label>
        </fieldset>
      </div>

      <aside class="panel match">
        <VersusTrack :state="creating ? 'creating' : 'idle'" :me="auth.user?.displayName ?? ''" :rival="null" />
        <div v-if="kit" class="brief">
          <h2>{{ kit.title }}</h2>
          <ol>
            <li v-for="r in kit.rounds" :key="r.number"><span class="num">{{ r.number }}</span>{{ r.title }}<span class="num muted">{{ Math.round(r.durationSeconds / 60) }} min</span></li>
          </ol>
          <p class="muted small">{{ minutes }} minutos no total. {{ mode === 'SOLO_GHOST' ? 'Partidas contra fantasma não mudam o rating.' : kit.ranked ? 'Este duelo vale rating.' : 'Desafio de treino: o duelo não muda o rating.' }}</p>
        </div>
        <p class="status" role="status">{{ creating ? (mode === 'DUEL' ? 'Abrindo a sala no servidor…' : 'O servidor está escolhendo o fantasma…') : '' }}</p>
        <p v-if="error" class="alert bad" role="alert"><AppIcon name="alert" /> {{ error }}</p>
        <button class="btn primary lg block" type="submit" :disabled="creating || !kit">
          <AppIcon v-if="creating" name="spinner" class="spin" />
          {{ creating ? 'Criando…' : mode === 'DUEL' ? 'Desafiar alguém' : 'Jogar contra fantasma' }}
        </button>
        <a v-if="kit" class="btn block" :href="`/api/kits/${kit.id}/starter.zip`" download><AppIcon name="download" /> Baixar starter</a>
      </aside>
    </form>

    <section class="panel join" aria-labelledby="convite">
      <div><h2 id="convite">Recebeu um convite?</h2><p class="muted small">Cole o link que seu adversário enviou.</p></div>
      <form @submit.prevent="openInvite">
        <label class="sr-only" for="codigo">Link ou código do convite</label>
        <input id="codigo" v-model="invite" class="input" placeholder="Link do convite" autocomplete="off" :aria-invalid="!!inviteError" aria-describedby="codigo-erro" @input="inviteError = null" />
        <button class="btn" type="submit">Abrir convite</button>
        <p id="codigo-erro" class="small err" role="alert">{{ inviteError }}</p>
      </form>
    </section>
  </div>
</template>

<style scoped>
.lobby { display: grid; grid-template-columns: minmax(0, 1fr) minmax(340px, 440px); gap: clamp(1.25rem, 3vw, 2.5rem); align-items: start; }
.choices { display: grid; gap: 1.75rem; }
legend { padding: 0; margin-bottom: .7rem; font: 700 1rem var(--display); color: var(--white); }
.two { grid-template-columns: 1fr 1fr; } .three { grid-template-columns: repeat(3, 1fr); }
.auto { grid-template-columns: repeat(auto-fill, minmax(140px, 1fr)); }
.hint { grid-column: 1 / -1; }
.mode > span { padding: 1.4rem; gap: .35rem; min-height: 168px; justify-content: flex-end; }
.mode .icon { margin-bottom: auto; color: var(--silver-2); transition: color var(--fast); }
.mode input:checked + span .icon { color: var(--ember); }
.mode strong { font: 700 1.2rem var(--display); }
.match { position: sticky; top: 1.5rem; display: grid; gap: 1rem; }
.match :deep(.versus) { --b: 64px; grid-template-columns: 112px minmax(0, 1fr) 112px; gap: .25rem; padding-bottom: 1.25rem; border-bottom: 1px solid var(--line); }
.match :deep(.badge) { font-size: 1.5rem; }
.match :deep(.tick:nth-child(even):not(.mid)) { display: none; }
.brief ol { margin: .75rem 0; }
.brief li { display: grid; grid-template-columns: 1.75rem 1fr auto; padding: .5rem 0; border-top: 1px solid var(--line); }
.brief li .num:first-child { color: var(--ember); }
.status:empty { display: none; }
.join { margin-top: 2.5rem; display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1.4fr); gap: 1rem 2rem; align-items: center; }
.join form { display: grid; grid-template-columns: 1fr auto; gap: .6rem; }
.err { grid-column: 1 / -1; color: var(--bad); } .err:empty { display: none; }
@media (max-width: 1000px) { .lobby { grid-template-columns: minmax(0, 1fr); } .match { position: static; } }
@media (max-width: 640px) { .two, .three { grid-template-columns: 1fr; } .mode > span { min-height: 120px; } .join, .join form { grid-template-columns: minmax(0, 1fr); } }
</style>
