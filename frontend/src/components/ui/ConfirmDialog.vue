<script setup lang="ts">
import { ref, watch } from 'vue'

// <dialog> nativo: foco preso, Esc fecha e o foco volta sozinho para quem abriu.
const props = defineProps<{ open: boolean; title: string; text: string; confirm: string; busy?: boolean; tone?: 'danger' | 'primary' }>()
const emit = defineEmits<{ confirm: []; close: [] }>()
const dialog = ref<HTMLDialogElement | null>(null)

watch(() => props.open, (open) => {
  if (open && !dialog.value?.open) dialog.value?.showModal()
  if (!open && dialog.value?.open) dialog.value.close()
})
</script>

<template>
  <dialog ref="dialog" aria-labelledby="confirm-title" @close="emit('close')" @click.self="emit('close')">
    <div class="body">
      <h2 id="confirm-title">{{ title }}</h2>
      <p class="muted">{{ text }}</p>
      <div class="actions">
        <button class="btn" type="button" autofocus @click="emit('close')">Voltar</button>
        <button class="btn" :class="tone === 'primary' ? 'primary' : 'danger confirm'" type="button" :disabled="busy" @click="emit('confirm')">{{ confirm }}</button>
      </div>
    </div>
  </dialog>
</template>

<style scoped>
dialog { width: min(440px, calc(100vw - 2rem)); padding: 0; color: inherit; background: var(--deep); border: 1px solid var(--line-2); border-radius: var(--r-lg); }
dialog[open] { animation: rise var(--mid) var(--ease); }
dialog::backdrop { background: #08090bcc; }
.body { padding: 1.5rem; display: grid; gap: .75rem; }
.actions { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: .6rem; margin-top: .75rem; }
.confirm { color: var(--bad); border-color: #f0756b66; }
</style>
