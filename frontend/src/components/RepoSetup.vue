<script setup lang="ts">
import { computed, ref } from 'vue'
import { api } from '../api/http'
import type { MatchSnapshot, RepoCheck } from '../api/types'
import { explain, starterUrl } from '../lib/labels'
import { looksLikeRepo, newGithubRepoUrl, remoteUrl, saveRepo, savedRepo, shortCommit, suggestedName } from '../lib/repo'
import AppIcon from './ui/AppIcon.vue'

// Antes da partida: starter → repositório → link verificado. Nada aqui é obrigatório: o .zip continua valendo.
const props = defineProps<{ match: MatchSnapshot }>()
const emit = defineEmits<{ verified: [url: string] }>()

const name = suggestedName(props.match.id, props.match.kitId)
const url = ref(savedRepo(props.match.id))
const checking = ref(false)
const check = ref<RepoCheck | null>(null)
const error = ref<string | null>(null)
const copied = ref(false)

const commands = computed(() => [
  `git init -b main`,
  `git add .`,
  `git commit -m "starter"`,
  `git remote add origin ${url.value.trim() && looksLikeRepo(url.value) ? remoteUrl(url.value) : `https://github.com/<seu-usuario>/${name}.git`}`,
  `git push -u origin main`,
].join('\n'))

async function verify() {
  checking.value = true
  error.value = null
  check.value = null
  try {
    check.value = await api.post<RepoCheck>(`/api/matches/${props.match.id}/repo-check`, { url: url.value })
    saveRepo(props.match.id, check.value.repo)
    url.value = check.value.repo
    emit('verified', check.value.repo)
  } catch (e) {
    error.value = explain(e, 'Não foi possível verificar o repositório.')
  } finally {
    checking.value = false
  }
}

async function copy() {
  try {
    await navigator.clipboard.writeText(commands.value)
    copied.value = true
    setTimeout(() => (copied.value = false), 2000)
  } catch {
    // sem permissão de área de transferência: o texto continua selecionável
  }
}
</script>

<template>
  <section id="repositorio" class="repo panel" aria-labelledby="repo-title">
    <div>
      <h2 id="repo-title">Prepare seu repositório</h2>
      <p class="muted small">Você trabalha no seu editor e envia com um clique: a cada envio, o Shipfight busca o último commit. O .zip continua valendo, se preferir.</p>
    </div>
    <ol class="steps">
      <li>
        <p><strong>Baixe o starter</strong> e extraia numa pasta nova. Ele é o ponto de partida: enviado sem mudanças, falha em todos os testes.</p>
        <a class="btn sm" :href="starterUrl(match.kitId, match.language.id)" download><AppIcon name="download" :size="16" /> Baixar starter</a>
      </li>
      <li>
        <p><strong>Crie um repositório público</strong> vazio, sem README. Sugerimos um nome com sufixo aleatório, para ninguém adivinhar.</p>
        <a class="btn sm" :href="newGithubRepoUrl(name, match.kitTitle)" target="_blank" rel="noopener noreferrer">
          <AppIcon name="arrow" :size="16" /> Criar no GitHub</a>
        <span class="muted small">GitLab também serve.</span>
      </li>
      <li>
        <p><strong>Suba o starter</strong> pelo terminal, de dentro da pasta:</p>
        <div class="code">
          <pre>{{ commands }}</pre>
          <button class="btn quiet sm" type="button" @click="copy">{{ copied ? 'Copiado' : 'Copiar' }}</button>
        </div>
      </li>
      <li>
        <p><strong>Cole o link e verifique.</strong></p>
        <form class="verify" @submit.prevent="verify">
          <label class="sr-only" for="repo-url">Link do repositório</label>
          <input id="repo-url" v-model="url" class="input" type="text" inputmode="url" spellcheck="false" autocomplete="off"
                 placeholder="https://github.com/seu-usuario/repositorio" required />
          <button class="btn" type="submit" :disabled="checking || !looksLikeRepo(url)">
            <AppIcon v-if="checking" name="spinner" class="spin" :size="16" />{{ checking ? 'Verificando…' : 'Verificar' }}</button>
        </form>
        <p v-if="check" class="alert ok" role="status"><AppIcon name="check" />
          <span>Pronto. Commit <code>{{ shortCommit(check.commit) }}</code>, {{ check.files }} arquivo{{ check.files === 1 ? '' : 's' }} de código{{ check.skipped ? `; ${check.skipped} outro${check.skipped === 1 ? '' : 's'} (README, imagens…) não ${check.skipped === 1 ? 'vai' : 'vão'} para a avaliação` : '' }}.</span></p>
        <p v-if="error" class="alert bad" role="alert"><AppIcon name="alert" /> {{ error }}</p>
      </li>
    </ol>
    <p class="muted small">O repositório precisa ser público durante a partida. O adversário não recebe o link, mas qualquer pessoa com ele vê o código.</p>
  </section>
</template>

<style scoped>
.repo { display: grid; gap: 1.1rem; }
.steps { counter-reset: s; display: grid; }
.steps li { counter-increment: s; position: relative; display: grid; gap: .55rem; justify-items: start; padding: .9rem 0 .9rem 2.2rem; border-top: 1px solid var(--line); color: var(--silver-2); font-size: .9375rem; }
.steps li::before { content: counter(s); position: absolute; left: 0; top: .9rem; font: 600 1rem var(--mono); color: var(--ember); }
.steps strong { color: var(--white); font-weight: 600; }
.code { position: relative; width: 100%; }
pre { margin: 0; padding: .75rem 5.5rem .75rem .9rem; font: .8125rem/1.6 var(--mono); color: var(--silver); background: var(--night); border: 1px solid var(--line); border-radius: var(--r); overflow-x: auto; white-space: pre; }
.code .btn { position: absolute; top: .35rem; right: .35rem; }
.verify { display: flex; gap: .5rem; width: 100%; }
.verify .input { flex: 1; min-width: 0; }
.alert { width: 100%; }
@media (max-width: 560px) { .verify { flex-direction: column; } }
</style>
