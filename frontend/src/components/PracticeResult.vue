<script setup lang="ts">
import { computed } from 'vue'
import type { Practice } from '../api/types'
import { caseLabel } from '../lib/labels'
import { shortCommit } from '../lib/repo'
import FeedbackList from './FeedbackList.vue'
import AppIcon from './ui/AppIcon.vue'

// Testes PÚBLICOS: o jogador já tem esses casos, então o diagnóstico vem inteiro (ADR 0023).
const props = defineProps<{ practice: Practice }>()

const failed = computed(() => props.practice.cases.filter((c) => c.status !== 'PASSED'))
const waiting = computed(() => props.practice.status === 'QUEUED' || props.practice.status === 'RUNNING')
</script>

<template>
  <div class="practice" aria-live="polite">
    <p v-if="practice.commit" class="muted small">Commit <code :title="practice.commit">{{ shortCommit(practice.commit) }}</code></p>
    <p v-if="waiting" class="state"><AppIcon name="spinner" class="spin" /> {{ practice.status === 'QUEUED' ? 'Na fila. Envios que valem ponto passam na frente.' : 'Rodando os testes públicos…' }}</p>
    <p v-else-if="practice.status === 'CANCELLED'" class="state muted">Substituído por um teste mais novo.</p>
    <p v-else-if="practice.status === 'FAILED'" class="alert bad"><AppIcon name="alert" /> O teste não pôde ser executado. Tente de novo.</p>
    <template v-else>
      <p class="score" :class="{ all: practice.passed === practice.total }">
        <strong class="num">{{ practice.passed }}/{{ practice.total }}</strong> testes públicos passaram
      </p>
      <FeedbackList :messages="practice.feedback" />
      <details v-for="testCase in failed.slice(0, 5)" :key="testCase.name" class="case" :open="testCase === failed[0]">
        <summary><AppIcon name="x" :size="15" /> <code>{{ testCase.name }}</code> <span>{{ caseLabel[testCase.status] ?? testCase.status }}</span></summary>
        <pre v-if="testCase.detail">{{ testCase.detail }}</pre>
      </details>
      <p v-if="failed.length > 5" class="muted small">E mais {{ failed.length - 5 }} casos com falha.</p>
      <details v-if="practice.stderr" class="case">
        <summary><AppIcon name="info" :size="15" /> Saída de erro (stderr)</summary>
        <pre>{{ practice.stderr }}</pre>
      </details>
    </template>
  </div>
</template>

<style scoped>
.practice { display: grid; gap: .75rem; }
.state { display: flex; gap: .55rem; align-items: center; font-size: .9rem; color: var(--silver); }
.score { font-size: .9375rem; color: var(--silver); }
.score strong { font-size: 1.35rem; font-weight: 600; color: var(--bad); margin-right: .3rem; }
.score.all strong { color: var(--ok); }
.case { border-top: 1px solid var(--line); padding-top: .5rem; }
summary { display: flex; align-items: baseline; gap: .45rem; cursor: pointer; font-size: .84rem; color: var(--bad); list-style: none; }
summary::-webkit-details-marker { display: none; }
summary .icon { position: relative; top: 2px; flex: none; }
summary code { color: var(--silver); overflow-wrap: anywhere; font-size: .8125rem; }
summary span { margin-left: auto; white-space: nowrap; }
.case:last-child summary:has(.icon) { color: var(--silver-2); }
pre { margin: .5rem 0 0; padding: .7rem .8rem; max-height: 260px; overflow: auto; font: .78rem/1.5 var(--mono); color: var(--silver); background: var(--night); border: 1px solid var(--line); border-radius: var(--r); white-space: pre-wrap; overflow-wrap: anywhere; }
</style>
