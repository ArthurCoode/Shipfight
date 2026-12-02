<script setup lang="ts">
import type { CaseView } from '../api/types'
import { caseLabel } from '../lib/labels'
import AppIcon from './ui/AppIcon.vue'

// Só o NOME do caso e o status: o conteúdo dos testes ocultos nunca chega ao cliente (seção 11.5).
defineProps<{ cases: CaseView[] }>()
</script>

<template>
  <ul class="cases">
    <li v-for="testCase in cases" :key="testCase.name" :class="{ pass: testCase.status === 'PASSED' }">
      <AppIcon :name="testCase.status === 'PASSED' ? 'check' : 'x'" :size="15" />
      <code>{{ testCase.name }}</code>
      <span>{{ caseLabel[testCase.status] ?? testCase.status }}</span>
    </li>
  </ul>
</template>

<style scoped>
.cases { display: grid; }
li { display: grid; grid-template-columns: 1.4rem minmax(0, 1fr) auto; align-items: baseline; gap: .25rem .4rem; padding: .4rem 0; border-top: 1px solid var(--line); font-size: .84rem; color: var(--bad); }
li.pass { color: var(--ok); }
li .icon { position: relative; top: 3px; }
code { color: var(--silver); overflow-wrap: anywhere; line-height: 1.4; font-size: .8125rem; }
li span { font-size: .8125rem; }
</style>
