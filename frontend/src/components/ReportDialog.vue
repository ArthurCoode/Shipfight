<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { api } from '../api/http'
import { explain } from '../lib/labels'
import AppIcon from './ui/AppIcon.vue'

// <dialog> nativo, como o ConfirmDialog: foco preso, Esc fecha, o foco volta para quem abriu.
const props = defineProps<{ open: boolean }>()
const emit = defineEmits<{ close: [] }>()
const route = useRoute()
const dialog = ref<HTMLDialogElement | null>(null)
const message = ref('')
const sending = ref(false)
const sent = ref(false)
const error = ref<string | null>(null)

// A partida aberta vai junto: quem lê o relato encontra os envios sem perguntar.
const matchId = computed(() => (typeof route.params.id === 'string' && /^[0-9a-f-]{36}$/.test(route.params.id) ? route.params.id : undefined))

watch(() => props.open, (open) => {
  if (open && !dialog.value?.open) {
    sent.value = false
    error.value = null
    dialog.value?.showModal()
  }
  if (!open && dialog.value?.open) dialog.value.close()
})

async function send() {
  sending.value = true
  error.value = null
  try {
    await api.post('/api/reports', { message: message.value, page: route.fullPath.slice(0, 200), matchId: matchId.value })
    message.value = ''
    sent.value = true
  } catch (e) {
    error.value = explain(e, 'Não foi possível enviar. Tente de novo.')
  } finally {
    sending.value = false
  }
}
</script>

<template>
  <dialog ref="dialog" aria-labelledby="report-title" @close="emit('close')" @click.self="emit('close')">
    <form class="body" @submit.prevent="send">
      <h2 id="report-title">Relatar problema</h2>
      <template v-if="sent">
        <p class="alert ok" role="status"><AppIcon name="check" /> Recebido. Obrigado: cada relato é lido durante o beta.</p>
        <div class="actions"><button class="btn primary" type="button" autofocus @click="emit('close')">Fechar</button></div>
      </template>
      <template v-else>
        <p class="muted small">Conte o que aconteceu e o que você esperava. A página atual{{ matchId ? ' e a partida' : '' }} vão junto. Não inclua senhas.</p>
        <label class="field">O que aconteceu
          <textarea v-model="message" class="input" rows="6" maxlength="2000" required autofocus />
        </label>
        <p v-if="error" class="alert bad" role="alert"><AppIcon name="alert" /> {{ error }}</p>
        <div class="actions">
          <button class="btn" type="button" @click="emit('close')">Cancelar</button>
          <button class="btn primary" type="submit" :disabled="sending || !message.trim()">{{ sending ? 'Enviando…' : 'Enviar relato' }}</button>
        </div>
      </template>
    </form>
  </dialog>
</template>

<style scoped>
dialog { width: min(520px, calc(100vw - 2rem)); padding: 0; color: inherit; background: var(--deep); border: 1px solid var(--line-2); border-radius: var(--r-lg); }
dialog[open] { animation: rise var(--mid) var(--ease); }
dialog::backdrop { background: #08090bcc; }
.body { padding: 1.5rem; display: grid; gap: .9rem; }
textarea { resize: vertical; min-height: 140px; }
.actions { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: .6rem; }
</style>
