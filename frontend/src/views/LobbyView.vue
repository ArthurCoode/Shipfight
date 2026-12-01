<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ApiError, api } from '../api/http'
import type { Kit, MatchMode, Rating, Tier } from '../api/types'

const router = useRouter()
const kits = ref<Kit[]>([])
const ratings = ref<Rating[]>([])
const tier = ref<Tier>('JUNIOR')
const loading = ref(true)
const creating = ref<string | null>(null)
const error = ref<string | null>(null)

const tiers: { value: Tier; label: string }[] = [
  { value: 'JUNIOR', label: 'Júnior' },
  { value: 'PLENO', label: 'Pleno' },
  { value: 'SENIOR', label: 'Sênior' },
]

onMounted(async () => {
  try {
    ;[kits.value, ratings.value] = await Promise.all([
      api.get<Kit[]>('/api/kits'), api.get<Rating[]>('/api/me/ratings'),
    ])
  } catch {
    error.value = 'Não foi possível carregar os desafios.'
  } finally {
    loading.value = false
  }
})

async function play(kitId: string, mode: MatchMode) {
  creating.value = kitId
  error.value = null
  try {
    const { matchId } = await api.post<{ matchId: string }>('/api/matches', { kitId, tier: tier.value, mode })
    await router.push({ name: 'match', params: { id: matchId } })
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : 'Não foi possível criar a partida.'
  } finally {
    creating.value = null
  }
}

const minutes = (kit: Kit) => Math.round(kit.rounds.reduce((sum, round) => sum + round.durationSeconds, 0) / 60)
</script>

<template>
  <section class="stack">
    <div class="row" style="justify-content: space-between">
      <div>
        <h1>Escolha um desafio</h1>
        <p class="muted">3 rodadas cronometradas sobre o mesmo projeto. O placar mede testes passando; o tempo só desempata.</p>
      </div>
      <div class="row">
        <span class="muted small">Faixa</span>
        <div class="segmented" role="group" aria-label="Faixa">
          <button v-for="option in tiers" :key="option.value" :class="{ active: tier === option.value }"
                  @click="tier = option.value">{{ option.label }}</button>
        </div>
      </div>
    </div>

    <p v-if="ratings.length" class="muted small">
      Seu rating:
      <span v-for="r in ratings" :key="r.language + r.tier" class="badge">
        {{ r.language }} {{ r.tier }} {{ Math.round(r.rating) }} ± {{ Math.round(r.deviation) }}
      </span>
    </p>

    <p v-if="loading" class="muted">Carregando…</p>
    <p v-if="error" class="error" role="alert">{{ error }}</p>

    <article v-for="kit in kits" :key="kit.id" class="panel stack">
      <div class="row" style="justify-content: space-between">
        <div>
          <h2>{{ kit.title }}</h2>
          <span class="muted small">{{ kit.language }} · versão {{ kit.version }} · {{ minutes(kit) }} min · {{ kit.ranked ? 'competitivo' : 'treino' }}</span>
        </div>
        <div class="row">
          <a class="button" :href="`/api/kits/${kit.id}/starter.zip`" download>Baixar starter</a>
          <button class="primary" :disabled="creating !== null" @click="play(kit.id, 'SOLO_GHOST')">
            {{ creating === kit.id ? 'Criando…' : 'Jogar contra fantasma' }}
          </button>
          <button :disabled="creating !== null" @click="play(kit.id, 'DUEL')">Desafiar alguém</button>
        </div>
      </div>
      <ol class="muted small" style="margin: 0; padding-left: 1.2rem">
        <li v-for="round in kit.rounds" :key="round.number">{{ round.title }} — {{ Math.round(round.durationSeconds / 60) }} min</li>
      </ol>
    </article>
  </section>
</template>
