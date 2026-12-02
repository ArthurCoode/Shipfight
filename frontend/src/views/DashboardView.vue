<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import type { Tier } from '../api/types'
import DailyCountdown from '../components/DailyCountdown.vue'
import MatchRows from '../components/MatchRows.vue'
import ScoreChart from '../components/ScoreChart.vue'
import AppIcon from '../components/ui/AppIcon.vue'
import EmptyState from '../components/ui/EmptyState.vue'
import ErrorState from '../components/ui/ErrorState.vue'
import { languageLabel, outcome, points, tierLabel, when } from '../lib/labels'
import { scoreSeries } from '../lib/stats'
import { useArenaStore } from '../stores/arena'
import { useAuthStore } from '../stores/auth'

const arena = useArenaStore()
const auth = useAuthStore()
onMounted(() => arena.loadAll())

const recent = computed(() => (arena.history ?? []).filter((item) => !arena.active.includes(item)).slice(0, 5))
const series = computed(() => scoreSeries(arena.history ?? []))
const top = computed(() => [...(arena.ratings ?? [])].sort((a, b) => b.rating - a.rating))
const stats = computed(() => {
  const s = arena.summary
  return [
    { label: 'Partidas decididas', value: String(s.played), note: `${s.wins} V · ${s.draws} E · ${s.losses} D` },
    { label: 'Aproveitamento', value: s.winRate === null ? '—' : `${Math.round(s.winRate * 100)}%`, note: s.winRate === null ? 'Sem partidas decididas' : 'Vitórias sobre o total' },
    { label: 'Média de pontos', value: points(s.average), note: 'Nas partidas terminadas' },
    { label: 'Melhor partida', value: points(s.best), note: s.streak > 1 ? `${s.streak} vitórias seguidas` : 'Maior pontuação' },
  ]
})
const tier = ref<Tier>('JUNIOR')
const tiers: Tier[] = ['JUNIOR', 'PLENO', 'SENIOR']
const challenges = computed(() => (arena.kits ?? []).filter((kit) => kit.tier === null || kit.tier === tier.value)
  .sort((a, b) => Number(!a.day) - Number(!b.day)))
const renew = () => Promise.all([arena.load('daily', true), arena.load('kits', true)])
const minutes = (rounds: { durationSeconds: number }[]) => Math.round(rounds.reduce((sum, r) => sum + r.durationSeconds, 0) / 60)
</script>

<template>
  <div>
    <header class="page-head">
      <div>
        <h1>Olá, {{ auth.user?.displayName }}</h1>
        <p>{{ arena.active.length ? 'Você tem partida em aberto. O relógio é o do servidor e não espera.' : 'Escolha um desafio e entre na próxima partida.' }}</p>
      </div>
      <RouterLink class="btn primary lg" :to="{ name: 'play' }">Encontrar partida <AppIcon name="arrow" class="go" /></RouterLink>
    </header>

    <section v-if="arena.active.length" class="open" aria-label="Partidas em aberto">
      <RouterLink v-for="item in arena.active" :key="item.id" :to="{ name: 'match', params: { id: item.id } }" class="live-item">
        <span class="tag live"><span class="dot pulse" />{{ outcome(item).text }}</span>
        <strong>{{ item.kitTitle }}</strong>
        <span class="muted small">{{ item.mode === 'DUEL' ? `Duelo${item.opponent ? ` contra ${item.opponent}` : ''}` : 'Contra fantasma' }} · {{ tierLabel[item.tier] }}</span>
        <span class="enter">Voltar à partida <AppIcon name="arrow" :size="16" /></span>
      </RouterLink>
    </section>

    <ErrorState v-if="arena.errors.history" :text="arena.errors.history" @retry="arena.load('history', true)" />
    <dl v-if="arena.history || !arena.errors.history" class="stats" :aria-busy="!arena.history">
      <div v-for="stat in stats" :key="stat.label">
        <dt>{{ stat.label }}</dt>
        <dd v-if="arena.history"><span class="num">{{ stat.value }}</span><small>{{ stat.note }}</small></dd>
        <dd v-else><span class="skeleton" style="height: 2.5rem; display: block" /></dd>
      </div>
    </dl>

    <div class="grid">
      <section class="panel wide">
        <div class="panel-head"><h2>Desempenho</h2><span class="muted small">Pontos por partida terminada</span></div>
        <div v-if="!arena.history && !arena.errors.history" class="skeleton" style="height: 220px" />
        <ScoreChart v-else-if="series.length" :points="series" />
        <EmptyState v-else-if="arena.history" icon="rating" title="Seu gráfico começa na primeira partida" text="Cada partida que você terminar vira uma barra aqui." />
      </section>

      <section class="panel">
        <div class="panel-head"><h2>Rating</h2><RouterLink class="link small" :to="{ name: 'rating' }">Ver detalhes</RouterLink></div>
        <ErrorState v-if="arena.errors.ratings" :text="arena.errors.ratings" @retry="arena.load('ratings', true)" />
        <div v-if="!arena.ratings && !arena.errors.ratings" class="skeleton" style="height: 140px" />
        <ol v-else-if="top.length" class="ranks">
          <li v-for="(r, index) in top" :key="r.language + r.tier">
            <span class="num muted">{{ index + 1 }}</span>
            <span>{{ languageLabel(r.language) }}<small class="muted"> {{ tierLabel[r.tier] }}</small></span>
            <strong class="num">{{ Math.round(r.rating) }}</strong>
          </li>
        </ol>
        <EmptyState v-else-if="arena.ratings" icon="lock" title="Ainda sem rating"
                    :text="arena.hasRanked ? 'Jogue um duelo em desafio competitivo para receber a primeira nota.' : 'O rating vale em duelos de desafios competitivos. Nenhum está publicado no momento.'" />
      </section>

      <section class="panel wide">
        <div class="panel-head"><h2>Partidas recentes</h2><RouterLink class="link small" :to="{ name: 'history' }">Ver todas</RouterLink></div>
        <div v-if="!arena.history && !arena.errors.history" class="skeleton" style="height: 160px" />
        <MatchRows v-else-if="recent.length" :items="recent" />
        <EmptyState v-else-if="arena.history" icon="history" title="Nenhuma partida encerrada" text="Quando você terminar uma, o resultado aparece aqui.">
          <RouterLink class="btn sm" :to="{ name: 'play' }">Jogar agora</RouterLink>
        </EmptyState>
      </section>

      <section class="panel">
        <div class="panel-head"><h2>Desafios de hoje</h2><DailyCountdown v-if="arena.daily && arena.dailyClock" :info="arena.daily" :clock="arena.dailyClock" @over="renew" /></div>
        <div class="tiers" role="group" aria-label="Faixa dos desafios"><button v-for="t in tiers" :key="t" type="button" :aria-pressed="tier === t" @click="tier = t">{{ tierLabel[t] }}</button></div>
        <ErrorState v-if="arena.errors.kits" :text="arena.errors.kits" @retry="arena.load('kits', true)" />
        <div v-else-if="!arena.kits" class="skeleton" style="height: 120px" />
        <EmptyState v-else-if="!arena.kits.length" icon="info" title="Nenhum desafio publicado" />
        <ul v-else class="kits">
          <li v-for="kit in challenges" :key="kit.id">
            <RouterLink :to="{ name: 'play', query: { desafio: kit.id } }">
              <strong>{{ kit.title }}</strong>
              <span class="muted small">{{ kit.day ? `${minutes(kit.rounds)} min · ${kit.languages.length} linguagens` : `Sempre disponível · ${kit.languages.map((l) => l.label).join(', ')}` }}</span>
              <AppIcon name="arrow" />
            </RouterLink>
          </li>
        </ul>
        <p v-if="arena.history?.length" class="muted small last">Última partida criada em {{ when(arena.history[0].createdAt) }}.</p>
      </section>
    </div>
  </div>
</template>

<style scoped>
.open { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(320px, 100%), 1fr)); gap: .75rem; margin-bottom: 1.25rem; }
.live-item { display: grid; justify-items: start; gap: .35rem; padding: 1.1rem 1.25rem; background: var(--deep); border: 1px solid #ff6b2459; border-radius: var(--r-lg); transition: border-color var(--fast), transform var(--fast) var(--ease); }
.live-item:hover { border-color: var(--ember); transform: translateY(-2px); }
.live-item strong { color: var(--white); margin-top: .3rem; }
.enter { display: inline-flex; gap: .4rem; align-items: center; margin-top: .5rem; color: var(--ember); font-weight: 600; font-size: .9375rem; }
.stats { display: grid; grid-template-columns: repeat(4, 1fr); border-block: 1px solid var(--line); }
.stats > div { padding: 1.4rem 1.5rem; border-left: 1px solid var(--line); }
.stats > div:first-child { border-left: 0; padding-left: 0; }
.stats dt { color: var(--silver-2); font-size: .875rem; }
.stats dd { margin-top: .5rem; }
.stats .num { display: block; font-size: clamp(1.7rem, 2.6vw, 2.35rem); line-height: 1.1; font-weight: 600; color: var(--white); }
.stats small { display: block; margin-top: .35rem; color: var(--silver-2); font-size: .84rem; }
.grid { display: grid; grid-template-columns: minmax(0, 2fr) minmax(280px, 1fr); gap: 1rem; margin-top: 1.25rem; }
.ranks li { display: grid; grid-template-columns: 1.5rem 1fr auto; align-items: baseline; padding: .7rem 0; border-top: 1px solid var(--line); }
.ranks li:first-child { border: 0; padding-top: 0; }
.ranks strong { color: var(--white); font-size: 1.35rem; }
.kits a { position: relative; display: grid; gap: .15rem; padding: .85rem 2rem .85rem 0; border-top: 1px solid var(--line); }
.kits li:first-child a { border-top: 0; padding-top: 0; }
.kits strong { color: var(--white); transition: color var(--fast); }
.kits .icon { position: absolute; right: 0; top: 50%; margin-top: -9px; color: var(--silver-2); transition: transform var(--fast) var(--ease), color var(--fast); }
.kits a:hover .icon { transform: translateX(3px); color: var(--ember); }
.tiers { display: flex; gap: 1.25rem; margin: -.4rem 0 1rem; border-bottom: 1px solid var(--line); } .tiers button { min-height: 44px; padding: 0; font: 500 .9375rem var(--body); color: var(--silver-2); background: none; border: 0; border-bottom: 2px solid transparent; cursor: pointer; } .tiers button:hover { color: var(--white); } .tiers button[aria-pressed="true"] { color: var(--white); border-color: var(--ember); }
.last { margin-top: 1rem; padding-top: 1rem; border-top: 1px solid var(--line); }
@media (max-width: 1000px) { .grid { grid-template-columns: minmax(0, 1fr); } .stats { grid-template-columns: 1fr 1fr; } .stats > div { padding: 1.1rem 1rem; } .stats > div:nth-child(odd) { border-left: 0; padding-left: 0; } .stats > div:nth-child(n+3) { border-top: 1px solid var(--line); } }
@media (max-width: 560px) { .page-head .btn { width: 100%; } }
</style>
