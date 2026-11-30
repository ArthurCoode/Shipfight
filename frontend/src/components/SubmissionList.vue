<script setup lang="ts">
import type { Submission } from '../api/types'
import FeedbackList from './FeedbackList.vue'

defineProps<{ submissions: Submission[] }>()

const statusLabel: Record<string, string> = {
  QUEUED: 'Na fila', RUNNING: 'Avaliando', DONE: 'Avaliada', FAILED: 'Falha na avaliação', CANCELLED: 'Substituída',
}

function time(iso: string) {
  return new Date(iso).toLocaleTimeString('pt-BR')
}
</script>

<template>
  <div class="stack">
    <p v-if="submissions.length === 0" class="muted small">Nenhuma submissão nesta rodada.</p>
    <article v-for="(submission, index) in submissions" :key="submission.id" class="item" :class="{ latest: index === 0 }">
      <div class="row" style="justify-content: space-between">
        <span class="small muted">#{{ submission.id }} · {{ time(submission.receivedAt) }}</span>
        <span v-if="submission.status !== 'ACCEPTED'" class="badge" :class="submission.status">
          {{ submission.status === 'LATE' ? 'Fora do prazo' : `Recusada: ${submission.rejectReason}` }}
        </span>
        <span v-else-if="submission.evaluation" class="badge" :class="submission.evaluation.status">
          {{ submission.evaluation.status === 'DONE'
            ? `${submission.evaluation.passed}/${submission.evaluation.total} testes`
            : statusLabel[submission.evaluation.status] }}
        </span>
      </div>
      <FeedbackList v-if="index === 0 && submission.evaluation" :messages="submission.evaluation.feedback ?? []" />
      <!-- Só o NOME do caso e o status: o conteúdo dos testes ocultos nunca chega ao cliente. -->
      <ul v-if="index === 0 && submission.evaluation?.cases.length" class="cases">
        <li v-for="testCase in submission.evaluation.cases" :key="testCase.name">
          <span class="badge" :class="testCase.status">{{ testCase.status }}</span>
          <code class="small">{{ testCase.name }}</code>
        </li>
      </ul>
    </article>
  </div>
</template>

<style scoped>
.item { padding: .6rem .7rem; border: 1px solid var(--border); border-radius: 8px; background: var(--panel-2); }
.item.latest { border-color: var(--accent); }
.cases { list-style: none; margin: .5rem 0 0; padding: 0; display: flex; flex-direction: column; gap: .25rem; max-height: 320px; overflow-y: auto; }
.cases li { display: flex; gap: .5rem; align-items: center; }
</style>
