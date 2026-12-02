<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import RatingBand from '../components/RatingBand.vue'
import HeroArena from '../components/landing/HeroArena.vue'
import AppIcon from '../components/ui/AppIcon.vue'
import BrandMark from '../components/ui/BrandMark.vue'
import { starterUrl, tierLabel } from '../lib/labels'
import { useArenaStore } from '../stores/arena'
import { useAuthStore } from '../stores/auth'

const REPO = 'https://github.com/ArthurCoode/Shipfight'
const auth = useAuthStore()
const arena = useArenaStore()
const menu = ref(false)
const scrolled = ref(false)
const toggle = ref<HTMLButtonElement | null>(null)

const links = [
  { to: '#partida', label: 'A partida' }, { to: '#desafios', label: 'Desafios' }, { to: '#avaliacao', label: 'Avaliação' },
  { to: '#confronto', label: 'Confronto' }, { to: '#rating', label: 'Rating' },
]
const enter = computed(() => (auth.user ? { name: 'dashboard' } : { name: 'login', query: { modo: 'cadastro' } }))
const enterLabel = computed(() => (auth.user ? 'Abrir o painel' : 'Criar conta'))

function onScroll() { scrolled.value = window.scrollY > 8 }
function onKey(event: KeyboardEvent) {
  if (event.key === 'Escape' && menu.value) {
    menu.value = false
    toggle.value?.focus()
  }
}
onMounted(() => {
  void arena.load('kits') // a lista de desafios é pública
  window.addEventListener('scroll', onScroll, { passive: true })
  window.addEventListener('keydown', onKey)
  onScroll()
})
onUnmounted(() => {
  window.removeEventListener('scroll', onScroll)
  window.removeEventListener('keydown', onKey)
})

// Números reais do desafio "API de Tarefas": testes ocultos acumulados e peso de cada rodada.
const rounds = [
  { n: 1, title: 'Validação', time: '15 min', tests: 6, fresh: 6, points: 100, text: 'Rejeite títulos ausentes, vazios ou só com espaços, sem gastar um id.' },
  { n: 2, title: 'Filtro por status', time: '15 min', tests: 14, fresh: 8, points: 100, text: 'Liste por status e recuse o que não é válido. A rodada 1 continua valendo.' },
  { n: 3, title: 'Robustez', time: '20 min', tests: 26, fresh: 12, points: 150, text: 'Limpe os dados, limite o tamanho e crie uma operação nova.' },
]
const pipeline = [
  { title: 'Envio', text: 'O zip é conferido antes de qualquer execução: caminhos, tamanho e tipos de arquivo.' },
  { title: 'Fila', text: 'O pedido entra na fila e sua tela acompanha cada mudança em tempo real.' },
  { title: 'Sandbox', text: 'Seu programa roda num container descartável, com o kernel isolado pelo gVisor.' },
  { title: 'Veredito', text: 'Os testes ocultos ficam do lado de fora. Só os comandos entram.' },
]
const flags = ['--runtime=runsc', '--network=none', '--read-only', '--memory=256m', '--cpus=0.5', '--pids-limit=64', '--cap-drop=ALL', '--user=10001:10001']
const duel = [
  { round: 'Validação', me: 100, rv: 83.33, meT: '6/6', rvT: '5/6' },
  { round: 'Filtro por status', me: 92.86, rv: 100, meT: '13/14', rvT: '14/14' },
  { round: 'Robustez', me: 138.46, rv: 126.92, meT: '24/26', rvT: '22/26' },
]
const feedback = [
  { icon: 'history', title: 'Regressão', text: 'O caso r1_rejeita_titulo_vazio, da rodada 1, passava antes e agora falha.' },
  { icon: 'bulb', title: 'Dica', text: 'Espaço em branco não é só o caractere de espaço: tabs e quebras de linha também contam.' },
  { icon: 'clock', title: 'Tempo', text: 'O caso excedeu 2000 ms. Verifique laços sem condição de saída.' },
] as const
const todays = computed(() => (arena.kits ?? []).filter((kit) => kit.day))
// Um de cada faixa, para caber na tela; sem diários, os permanentes.
const sample = computed(() => todays.value.length
  ? (['JUNIOR', 'PLENO', 'SENIOR'] as const).flatMap((tier) => todays.value.filter((kit) => kit.tier === tier).slice(0, 1))
  : (arena.kits ?? []))
const languages = computed(() => [...new Set((arena.kits ?? []).flatMap((kit) => kit.languages.map((l) => l.label)))])
const minutes = (list: { durationSeconds: number }[]) => Math.round(list.reduce((sum, r) => sum + r.durationSeconds, 0) / 60)
</script>

<template>
  <div class="landing">
    <header class="nav" :class="{ scrolled: scrolled || menu }">
      <div class="wrap">
        <RouterLink to="/" aria-label="Shipfight, início"><BrandMark /></RouterLink>
        <nav class="links" aria-label="Seções"><a v-for="l in links" :key="l.to" :href="l.to">{{ l.label }}</a></nav>
        <div class="acts">
          <RouterLink v-if="!auth.user" class="btn quiet sm signin" :to="{ name: 'login' }">Entrar</RouterLink>
          <RouterLink class="btn primary sm" :to="enter">{{ enterLabel }}</RouterLink>
          <button ref="toggle" class="btn quiet sm burger" type="button" :aria-expanded="menu" aria-controls="menu" aria-label="Menu" @click="menu = !menu"><AppIcon :name="menu ? 'x' : 'menu'" :size="22" /></button>
        </div>
      </div>
      <nav v-show="menu" id="menu" class="sheet" aria-label="Menu">
        <a v-for="l in links" :key="l.to" :href="l.to" @click="menu = false">{{ l.label }}</a>
        <RouterLink v-if="!auth.user" :to="{ name: 'login' }">Entrar</RouterLink>
      </nav>
    </header>

    <main id="conteudo" tabindex="-1">
      <section class="hero">
        <div class="wrap">
          <h1>Não apenas escreva código. <span>Prove do que você é capaz.</span></h1>
          <div class="pitch">
            <p>Shipfight é a competição em que desenvolvedores constroem funcionalidades reais, no mesmo projeto e contra o mesmo relógio. Testes ocultos decidem quem vence.</p>
            <div class="row">
              <RouterLink class="btn primary lg" :to="enter">{{ auth.user ? 'Abrir o painel' : 'Criar conta e competir' }} <AppIcon name="arrow" class="go" /></RouterLink>
              <a class="btn lg" href="#partida">Ver como funciona</a>
            </div>
          </div>
        </div>
        <div class="wrap stage"><HeroArena /></div>
      </section>

      <section id="partida" class="sec">
        <div class="wrap">
          <div class="lead"><h2>Uma partida, três rodadas, o mesmo código</h2><p>Você recebe um projeto que funciona e precisa evoluí-lo. Cada rodada roda de novo os testes das anteriores: quebrar o que já estava pronto custa pontos.</p></div>
          <ol class="rounds">
            <li v-for="r in rounds" :key="r.n">
              <div class="top"><span class="num big">{{ r.n }}</span><span class="num muted">{{ r.time }}</span></div>
              <h3>{{ r.title }}</h3>
              <p class="muted">{{ r.text }}</p>
              <div class="ticks" aria-hidden="true"><i v-for="t in r.tests" :key="t" :class="{ fresh: t > r.tests - r.fresh }" /></div>
              <div class="foot"><span><b class="num">{{ r.tests }}</b> testes ocultos</span><span>até <b class="num">{{ r.points }}</b> pontos</span></div>
            </li>
          </ol>
          <p class="muted note">O placar mede testes aprovados. O tempo só serve para desempatar.</p>
        </div>
      </section>

      <section id="desafios" class="sec deep">
        <div class="wrap split">
          <div class="lead"><h2>Desafios novos todos os dias</h2>
            <p>Nada de quebra-cabeça. São regras de negócio, contratos de entrada e saída e casos de borda que um bom time pegaria na revisão. Você usa o seu editor{{ languages.length > 1 ? ` e escolhe entre ${languages.slice(0, -1).join(', ')} e ${languages.at(-1)}` : ' e as suas ferramentas' }}.</p>
            <p v-if="arena.errors.kits" class="muted">A lista de desafios não carregou agora. <button class="link plain" type="button" @click="arena.load('kits', true)">Tentar de novo</button></p>
            <div v-else-if="!arena.kits" class="skeleton" style="height: 64px" />
            <ul v-else class="kits">
              <li v-for="kit in sample" :key="kit.id"><div><b>{{ kit.title }}</b><span class="muted small">{{ kit.tier ? `${tierLabel[kit.tier]} · ` : '' }}{{ kit.rounds.length }} rodadas · {{ minutes(kit.rounds) }} min</span></div>
                <a class="btn sm" :href="starterUrl(kit.id, kit.languages[0].id)" download><AppIcon name="download" :size="16" /> Starter</a></li>
            </ul>
            <p v-if="todays.length > sample.length" class="muted small">Hoje são {{ todays.length }} desafios, em três faixas.</p>
          </div>
          <div class="term" role="img" aria-label="Protocolo do desafio: um comando JSON por linha e uma resposta JSON por linha.">
            <div class="bar" aria-hidden="true"><span>python main.py</span></div>
            <pre aria-hidden="true"><span class="i">→ {"id": 1, "op": "create_task",</span>
<span class="i">   "args": {"title": "   "}}</span>
<span class="e">← {"id": 1, "ok": false,</span>
<span class="e">   "error": "TITLE_REQUIRED"}</span>

<span class="i">→ {"id": 2, "op": "create_task",</span>
<span class="i">   "args": {"title": "Comprar pão"}}</span>
<span class="o">← {"id": 2, "ok": true, "data":</span>
<span class="o">   {"id": 1, "title": "Comprar pão",</span>
<span class="o">    "status": "todo"}}</span></pre>
          </div>
        </div>
      </section>

      <section id="avaliacao" class="sec">
        <div class="wrap">
          <div class="lead"><h2>Avaliação automática, sem opinião</h2><p>Nenhuma pessoa e nenhuma IA decide o resultado. A mesma submissão, com a mesma versão do desafio, gera sempre o mesmo placar.</p></div>
          <ol class="pipe"><li v-for="(step, i) in pipeline" :key="step.title"><span class="num">{{ i + 1 }}</span><h3>{{ step.title }}</h3><p class="muted">{{ step.text }}</p></li></ol>
          <div class="sandbox"><h3>O isolamento, por extenso</h3><ul><li v-for="f in flags" :key="f"><code>{{ f }}</code></li></ul></div>
        </div>
      </section>

      <section id="confronto" class="sec deep">
        <div class="wrap">
          <div class="lead"><h2>Solução contra solução, rodada a rodada</h2><p>Enfrente um fantasma, que é a gravação de outra partida, ou convide alguém para um duelo ao vivo. Durante a rodada ninguém vê o placar do outro. Quando ela fecha, os dois veem tudo, menos o código.</p></div>
          <div class="board">
            <div class="legend"><b>Você</b><span class="muted">Exemplo de resultado</span><b>Adversário</b></div>
            <div v-for="d in duel" :key="d.round" class="line">
              <span class="num v">{{ d.meT }}</span><div class="l"><i :style="{ width: `${d.me / 1.5}%` }" /></div><span class="name">{{ d.round }}</span><div class="r"><i :style="{ width: `${d.rv / 1.5}%` }" /></div><span class="num v">{{ d.rvT }}</span>
            </div>
            <div class="total"><strong class="num">331,32</strong><span class="muted">Pontuação final</span><strong class="num">310,26</strong></div>
          </div>
        </div>
      </section>

      <section id="rating" class="sec">
        <div class="wrap split even">
          <div class="lead"><h2>Um rating que admite o que não sabe</h2>
            <p>Duelos em desafios competitivos movem sua nota no Glicko-2, separada por linguagem e faixa. Você começa em 1500, com uma margem larga. A cada duelo ela estreita, e a nota passa a dizer mais sobre você.</p>
            <p class="muted">A classificação é pessoal: só você vê suas notas. Partidas de treino e contra fantasma não contam.</p></div>
          <div class="bands">
            <div><p>Antes do primeiro duelo <b class="num">1500 ± 350</b></p><RatingBand :rating="1500" :deviation="350" /></div>
            <div><p>Depois de vencer um adversário igual <b class="num">1662 ± 290</b></p><RatingBand :rating="1662.31" :deviation="290.32" /></div>
          </div>
        </div>
      </section>

      <section id="evolucao" class="sec deep">
        <div class="wrap split even rev">
          <div class="feed"><div v-for="f in feedback" :key="f.title"><AppIcon :name="f.icon" :size="22" /><div><h3>{{ f.title }}</h3><p>{{ f.text }}</p></div></div></div>
          <div class="lead"><h2>Cada erro diz onde olhar</h2><p>O feedback aponta a regressão que você causou, o laço que não termina e a borda que faltou, sem entregar a resposta esperada. No painel, seu histórico mostra aproveitamento, média e melhor partida.</p></div>
        </div>
      </section>

      <section class="cta">
        <svg viewBox="0 0 1200 520" preserveAspectRatio="xMaxYMid slice" aria-hidden="true"><path d="M960 0h150L850 520H700z" fill="#e85a17" /><path d="M1140 0h60v300l-110 220H880z" fill="#101114" opacity=".14" /></svg>
        <div class="wrap"><h2>O cronômetro está parado. Por enquanto.</h2>
          <RouterLink class="btn lg dark" :to="enter">{{ auth.user ? 'Encontrar partida' : 'Criar conta e competir' }} <AppIcon name="arrow" class="go" /></RouterLink></div>
      </section>
    </main>

    <footer class="foot-page">
      <div class="wrap">
        <div><BrandMark /><p class="muted small">Competição de construção de software, de código aberto sob Apache-2.0.</p></div>
        <nav aria-label="Rodapé"><a v-for="l in links" :key="l.to" :href="l.to">{{ l.label }}</a></nav>
        <nav aria-label="Projeto"><a :href="REPO" rel="noopener">Código no GitHub</a><a :href="`${REPO}/blob/main/CONTRIBUTING.md`" rel="noopener">Como contribuir</a><a :href="`${REPO}/blob/main/SECURITY.md`" rel="noopener">Segurança</a></nav>
      </div>
    </footer>
  </div>
</template>

<style scoped>
.landing { overflow-x: clip; }
.wrap { width: 100%; max-width: calc(var(--wrap) + 2 * var(--gutter)); margin-inline: auto; padding-inline: var(--gutter); }
.nav { position: sticky; top: 0; z-index: 30; border-bottom: 1px solid transparent; transition: background var(--mid), border-color var(--mid); }
.nav.scrolled { background: var(--night); border-color: var(--line); }
.nav .wrap { display: grid; grid-template-columns: 1fr auto 1fr; align-items: center; min-height: 72px; }
.nav .wrap > a { width: fit-content; padding: .6rem 0; }
.links { display: flex; gap: 2rem; }
.links a { position: relative; padding: .6rem 0; font-size: .9375rem; color: var(--silver-2); transition: color var(--fast); }
.links a::after { content: ""; position: absolute; left: 0; right: 0; bottom: .3rem; height: 2px; background: var(--ember); transform: scaleX(0) skewX(-30deg); transform-origin: left; transition: transform var(--mid) var(--ease); }
.links a:hover { color: var(--white); } .links a:hover::after { transform: scaleX(1) skewX(-30deg); }
.acts { display: flex; justify-content: flex-end; gap: .4rem; }
.burger { display: none; padding-inline: .6rem; }
.sheet { display: grid; padding: .5rem var(--gutter) 1.5rem; background: var(--night); }
.sheet a { padding: .9rem 0; border-top: 1px solid var(--line); font-weight: 500; }

.hero { min-height: calc(100svh - 72px); display: flex; flex-direction: column; gap: clamp(2rem, 4.5vh, 3rem); padding: clamp(1.75rem, 5vh, 3.75rem) 0 clamp(2rem, 4vh, 3.5rem); }
.hero h1 { font-size: clamp(2.4rem, 5.6vw, 5rem); font-weight: 800; line-height: 1.02; letter-spacing: -.045em; animation: rise .5s var(--ease); }
.hero h1 span { display: block; color: var(--ember); }
.pitch { display: grid; grid-template-columns: minmax(0, 1fr) auto; gap: 1.5rem 3rem; align-items: end; margin-top: clamp(1.25rem, 3vh, 2rem); animation: rise .5s .08s var(--ease) backwards; }
.pitch p { max-width: 58ch; font-size: clamp(1.0625rem, 1.3vw, 1.2rem); line-height: 1.55; }
.stage { animation: rise .6s .16s var(--ease) backwards; }

.sec { padding: clamp(4.5rem, 11vh, 8rem) 0; scroll-margin-top: 0; }
.deep { background: var(--deep); border-block: 1px solid var(--line); }
.lead { max-width: 720px; display: grid; gap: 1.1rem; }
.lead h2 { font-size: clamp(1.9rem, 3.7vw, 3.1rem); font-weight: 800; letter-spacing: -.04em; line-height: 1.08; }
.lead p { font-size: 1.0625rem; max-width: 62ch; }
.split { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1.05fr); gap: clamp(2rem, 6vw, 5.5rem); align-items: center; }

.rounds { display: grid; grid-template-columns: 15fr 15fr 20fr; margin-top: clamp(2.5rem, 6vh, 4rem); border-top: 1px solid var(--line-2); }
.rounds li { display: flex; flex-direction: column; gap: .6rem; padding: 1.75rem 1.75rem 0; border-left: 1px solid var(--line-2); transition: background var(--mid); }
.rounds li:first-child { border-left: 0; padding-left: 0; } .rounds li:last-child { padding-right: 0; }
.top { display: flex; justify-content: space-between; align-items: baseline; }
.big { font-size: 3.5rem; line-height: 1; font-weight: 500; color: var(--ember); }
.rounds h3 { font-size: 1.4rem; } .rounds p { min-height: 4.8em; }
.ticks { display: flex; flex-wrap: wrap; gap: 4px; min-height: 48px; align-content: flex-start; } .ticks i { width: 5px; height: 20px; background: #92969f80; transform: skewX(-20deg); } .ticks .fresh { background: var(--ember); }
.foot { display: flex; flex-wrap: wrap; justify-content: space-between; gap: .25rem 1rem; padding-top: .9rem; border-top: 1px solid var(--line); font-size: .9375rem; color: var(--silver-2); } .foot b { color: var(--white); font-weight: 600; }
.note { margin-top: 2rem; }

.kits { margin-top: .5rem; border-bottom: 1px solid var(--line-2); } .kits li { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: .75rem; padding: 1rem 0; border-top: 1px solid var(--line-2); } .kits b, .kits span { display: block; } .kits b { color: var(--white); }
.plain { padding: 0 0 1px; border: 0; background-color: transparent; font: inherit; cursor: pointer; }
.term { background: var(--night); border: 1px solid var(--line-2); border-radius: var(--r-lg); overflow: hidden; }
.term .bar { padding: .8rem 1.4rem; border-bottom: 1px solid var(--line); font: 500 .84rem var(--mono); color: var(--silver-2); }
.term pre { margin: 0; padding: 1.6rem 1.4rem 1.9rem; font-size: clamp(.8rem, 1.15vw, 1rem); line-height: 1.7; overflow-x: auto; }
.i { color: var(--silver-2); } .o { color: var(--white); } .e { color: var(--ember); }

.pipe { display: grid; grid-template-columns: repeat(4, 1fr); margin-top: clamp(2.5rem, 6vh, 4rem); }
.pipe li { position: relative; padding: 2rem 1.75rem 0 0; border-top: 2px solid var(--line-2); } .pipe li::before { content: ""; position: absolute; top: -8px; left: 0; width: 7px; height: 14px; background: var(--ember); transform: skewX(-20deg); }
.pipe .num { color: var(--silver-2); font-size: .9rem; } .pipe h3 { font-size: 1.35rem; margin: .35rem 0 .5rem; }
.sandbox { display: grid; grid-template-columns: 220px 1fr; gap: 1.5rem 2rem; margin-top: 3.5rem; padding-top: 2rem; border-top: 1px solid var(--line); }
.sandbox ul { display: grid; grid-template-columns: repeat(4, auto); justify-content: space-between; gap: .75rem 1.5rem; } .sandbox code { font-size: .9375rem; color: var(--silver); }

.board { margin-top: clamp(2.5rem, 6vh, 4rem); }
.legend, .total { display: grid; grid-template-columns: 1fr auto 1fr; align-items: baseline; } .legend b { color: var(--white); } .legend b:last-child, .total strong:last-child { text-align: right; }
.line { display: grid; grid-template-columns: 4.2rem 1fr 190px 1fr 4.2rem; align-items: center; padding: 1.25rem 0; border-top: 1px solid var(--line); } .legend + .line { margin-top: 1rem; }
.v { color: var(--white); } .v:last-child { text-align: right; } .name { text-align: center; color: var(--silver-2); }
.l, .r { height: 26px; background: var(--night); transform: skewX(-20deg); } .l { display: flex; justify-content: flex-end; } .l i { background: var(--ember); } .r i { display: block; height: 100%; background: var(--silver); }
.total { padding-top: 1.5rem; border-top: 1px solid var(--line-2); } .total strong { font-size: clamp(2rem, 5vw, 3.75rem); font-weight: 600; line-height: 1.1; color: var(--silver); } .total strong:first-child { color: var(--ember); }

.bands { display: grid; gap: 2.75rem; } .bands p { display: flex; flex-wrap: wrap; justify-content: space-between; gap: .25rem 1rem; margin-bottom: 1rem; } .bands b { color: var(--white); font-weight: 600; }
.feed > div { display: grid; grid-template-columns: 2.5rem 1fr; padding: 1.5rem 0; border-top: 1px solid var(--line-2); } .feed > div:last-child { border-bottom: 1px solid var(--line-2); } .feed .icon { color: var(--ember); margin-top: .1rem; } .feed p { color: var(--silver-2); margin-top: .25rem; overflow-wrap: anywhere; }

.cta { position: relative; overflow: hidden; background: var(--ember); color: var(--night); } .cta > svg { position: absolute; inset: 0; width: 100%; height: 100%; }
.cta .wrap { position: relative; display: grid; justify-items: start; gap: 2.25rem; padding-block: clamp(5rem, 16vh, 9rem); } .cta h2 { max-width: 15ch; font-size: clamp(2.4rem, 6vw, 5rem); font-weight: 800; letter-spacing: -.045em; line-height: 1.02; color: var(--night); }
.dark { background: var(--night); border-color: var(--night); color: var(--white); } .dark:hover { background: var(--deep) !important; border-color: var(--deep) !important; } .dark:focus-visible { outline-color: var(--night); }
.foot-page { padding: 3.5rem 0; } .foot-page .wrap { display: grid; grid-template-columns: 1fr auto auto; gap: 2rem clamp(2rem, 7vw, 6rem); } .foot-page p { margin-top: .8rem; max-width: 36ch; } .foot-page nav { display: grid; align-content: start; } .foot-page nav a { padding: .35rem 0; color: var(--silver-2); transition: color var(--fast); } .foot-page nav a:hover { color: var(--ember); }

@media (max-width: 1000px) {
  .links { display: none; } .burger { display: inline-flex; } .nav .wrap { grid-template-columns: 1fr auto; }
  .pitch, .split { grid-template-columns: minmax(0, 1fr); } .rev .lead { order: -1; }
  .pipe { grid-template-columns: 1fr 1fr; gap: 2.5rem 0; } .sandbox { grid-template-columns: 1fr; } .sandbox ul { grid-template-columns: repeat(2, auto); justify-content: start; gap: .6rem 3rem; }
}
@media (max-width: 760px) {
  .rounds { grid-template-columns: 1fr; border: 0; } .rounds li, .rounds li:first-child, .rounds li:last-child { padding: 1.5rem 0 2rem; border: 0; border-top: 1px solid var(--line-2); } .rounds p, .ticks { min-height: 0; }
  .line { grid-template-columns: 1fr 1fr; gap: .5rem 4px; } .name { grid-column: 1 / -1; grid-row: 1; text-align: left; color: var(--white); } .line .v { grid-row: 3; } .l, .r { grid-row: 2; height: 18px; }
  .foot-page .wrap { grid-template-columns: 1fr 1fr; } .foot-page .wrap > div { grid-column: 1 / -1; }
}
@media (pointer: coarse) { .foot-page nav a { padding: .65rem 0; } }
@media (max-width: 560px) { .signin { display: none; } .pitch .btn, .cta .btn { width: 100%; } .pipe { grid-template-columns: 1fr; } .sandbox ul { grid-template-columns: 1fr; } .foot-page nav a { padding: .6rem 0; } }
</style>
