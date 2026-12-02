<script setup lang="ts">
import AppIcon from '../ui/AppIcon.vue'

// A interface da partida como HTML. O enunciado, o código e os casos são os da rodada 1 do
// desafio "API de Tarefas"; 5 de 6 testes valem 83,33 pontos pela fórmula real (100 × 5/6).
const cases = [
  'r1_rejeita_titulo_vazio', 'r1_rejeita_titulo_ausente', 'r1_rejeita_titulo_null',
  'r1_rejeita_titulo_so_espacos', 'r1_rejeita_titulo_com_tab_e_quebra_de_linha', 'r1_rejeitada_nao_consome_id',
]
const code: { t: ' ' | '+'; s: string }[] = [
  { t: ' ', s: 'def create_task(title, status="todo"):' },
  { t: ' ', s: '    global _next_id' },
  { t: '+', s: '    if title is None or not title.strip():' },
  { t: '+', s: '        raise BusinessError("TITLE_REQUIRED")' },
  { t: ' ', s: '    task = {"id": _next_id, "title": title,' },
  { t: ' ', s: '            "status": status}' },
  { t: ' ', s: '    _tasks.append(task)' },
  { t: ' ', s: '    _next_id += 1' },
  { t: ' ', s: '    return dict(task)' },
]
</script>

<template>
  <div class="frame" role="img" aria-label="Interface de uma rodada: código alterado, seis testes ocultos aprovados e placar de 100 a 83,33.">
    <div class="hud" aria-hidden="true">
      <div class="who"><span>Você</span><b class="num">100,00</b></div>
      <div class="mid"><span class="steps"><i class="now" /><i /><i /></span><b class="num">06:42</b><span>Rodada 1 · Validação</span></div>
      <div class="who rival"><b class="num">83,33</b><span>Adversário</span></div>
      <i class="lane me" /><i class="lane rv" />
    </div>
    <div class="body" aria-hidden="true">
      <pre class="code"><span class="file">tasks.py</span><code v-for="(line, i) in code" :key="i" :class="{ add: line.t === '+' }"><em>{{ i + 18 }}</em>{{ line.t }} {{ line.s }}</code></pre>
      <div class="judge">
        <div class="head"><b>Testes ocultos</b><span class="num">6/6</span></div>
        <ul><li v-for="(c, i) in cases" :key="c" :style="{ '--i': i }"><AppIcon name="check" :size="15" /><code>{{ c }}</code></li></ul>
      </div>
    </div>
  </div>
</template>

<style scoped>
.frame { background: var(--deep); border: 1px solid var(--line-2); border-radius: var(--r-lg); overflow: hidden; box-shadow: 0 40px 80px -30px #000; }
.hud { position: relative; display: grid; grid-template-columns: 1fr auto 1fr; align-items: center; gap: 1rem; padding: 1rem 1.5rem 1.15rem; border-bottom: 1px solid var(--line); }
.who { display: flex; align-items: baseline; gap: 1rem; color: var(--silver-2); } .who b { font-size: 1.75rem; font-weight: 600; color: var(--white); }
.rival { justify-content: flex-end; } .rival b { color: var(--silver); }
.mid { display: flex; align-items: center; gap: 1rem; font-size: .875rem; color: var(--silver-2); } .mid b { font-size: 1.75rem; font-weight: 600; color: var(--white); }
.steps { display: flex; gap: 3px; } .steps i { width: 18px; height: 5px; background: var(--line-2); transform: skewX(-20deg); } .steps .now { background: var(--ember); }
.lane { position: absolute; bottom: -1px; height: 3px; } .lane.me { left: 0; width: 50%; background: var(--ember); transform-origin: left; animation: in 1s .5s var(--ease) backwards; }
.lane.rv { right: 0; width: 41.66%; background: var(--silver); transform-origin: right; animation: in 1s .5s var(--ease) backwards; }
.body { display: grid; grid-template-columns: minmax(0, 1.35fr) minmax(0, 1fr); }
.code { margin: 0; padding: 1.1rem 0; font-size: .9rem; line-height: 1.75; overflow: hidden; }
.file { display: block; padding: 0 1.5rem .5rem; font-size: .8125rem; color: var(--silver-2); }
.code code { display: block; padding: 0 1.5rem; white-space: pre; color: var(--silver); }
.code em { display: inline-block; width: 2.25rem; font-style: normal; color: #92969f99; }
.code .add { background: #ff7a1a1f; color: #ffc2a3; box-shadow: inset 3px 0 0 var(--ember); }
.judge { padding: 1.1rem 1.5rem; border-left: 1px solid var(--line); }
.head { display: flex; justify-content: space-between; margin-bottom: .6rem; font-size: .9rem; color: var(--white); } .head .num { color: var(--ok); }
li { display: flex; align-items: center; gap: .6rem; padding: .42rem 0; font-size: .8125rem; border-top: 1px solid var(--line); color: var(--ok); animation: pass .35s calc(.7s + var(--i) * .22s) var(--ease) backwards; }
li code { color: var(--silver); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
@keyframes pass { from { opacity: 0; transform: translateX(-8px); } }
@keyframes in { from { transform: scaleX(0); } }
@media (max-width: 820px) {
  .hud { padding: .9rem 1rem 1rem; grid-template-columns: 1fr 1fr; } .mid { grid-column: 1 / -1; grid-row: 1; justify-content: space-between; } .mid > span:last-child { display: none; }
  .who { gap: .6rem; } .who b, .mid b { font-size: 1.4rem; }
  .body { grid-template-columns: minmax(0, 1fr); } .judge { border-left: 0; border-top: 1px solid var(--line); padding: 1rem; } .code { font-size: .78rem; } .code code, .file { padding-inline: 1rem; } .code em { width: 1.75rem; }
}
</style>
