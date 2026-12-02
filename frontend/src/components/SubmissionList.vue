<script setup lang="ts">
import type { Submission } from '../api/types'
import { rejectLabel } from '../lib/labels'
import { shortCommit } from '../lib/repo'
import CaseList from './CaseList.vue'
import FeedbackList from './FeedbackList.vue'
import AppIcon from './ui/AppIcon.vue'

defineProps<{ submissions: Submission[] }>()

const statusLabel: Record<string, string> = {
  QUEUED: 'Na fila', RUNNING: 'Avaliando', DONE: 'Avaliada', FAILED: 'Falha na avaliação', CANCELLED: 'Substituída',
}

function badge(s: Submission): { text: string; tone: string; busy?: boolean } {
  if (s.status === 'LATE') return { text: 'Fora do prazo', tone: 'bad' }
  if (s.status === 'REJECTED') return { text: 'Recusada', tone: 'bad' }
  const e = s.evaluation
  if (!e) return { text: 'Recebida', tone: 'mute' }
  if (e.status === 'DONE') {
    const all = e.passed === e.total
    return { text: `${e.passed}/${e.total} testes`, tone: all ? 'ok' : e.passed ? 'live' : 'bad' }
  }
  const busy = e.status === 'QUEUED' || e.status === 'RUNNING'
  return { text: statusLabel[e.status], tone: busy ? 'live' : e.status === 'FAILED' ? 'bad' : 'mute', busy }
}

const time = (iso: string) => new Date(iso).toLocaleTimeString('pt-BR')
</script>

<template>
  <div aria-live="polite">
    <p v-if="submissions.length === 0" class="muted small">Nenhum envio nesta rodada.</p>
    <TransitionGroup name="list" tag="ol">
      <li v-for="(submission, index) in submissions" :key="submission.id">
        <div class="row between">
          <span class="small" :class="{ muted: index }">{{ index === 0 ? 'Último envio' : 'Envio' }} às {{ time(submission.receivedAt) }}<template v-if="submission.commit"> · <code :title="submission.commit">{{ shortCommit(submission.commit) }}</code></template></span>
          <span class="tag" :class="badge(submission).tone">
            <AppIcon v-if="badge(submission).busy" name="spinner" class="spin" :size="14" />{{ badge(submission).text }}
          </span>
        </div>
        <p v-if="submission.rejectReason" class="small muted">Motivo: {{ rejectLabel[submission.rejectReason] ?? submission.rejectReason }}.</p>
        <template v-if="index === 0 && submission.evaluation">
          <FeedbackList :messages="submission.evaluation.feedback ?? []" />
          <CaseList v-if="submission.evaluation.cases.length" :cases="submission.evaluation.cases" />
        </template>
      </li>
    </TransitionGroup>
  </div>
</template>

<style scoped>
li { display: grid; gap: .85rem; padding: .85rem 0; border-top: 1px solid var(--line); }
li:first-child { border-top: 0; padding-top: 0; }
.list-enter-active { transition: opacity var(--mid), transform var(--mid) var(--ease); }
.list-enter-from { opacity: 0; transform: translateY(-8px); }
</style>
