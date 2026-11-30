<script setup lang="ts">
import { ref } from 'vue'

defineProps<{ disabled?: boolean; busy?: boolean }>()
const emit = defineEmits<{ file: [File] }>()

const dragging = ref(false)
const input = ref<HTMLInputElement | null>(null)

function pick(files: FileList | null | undefined) {
  const file = files?.[0]
  if (file) {
    emit('file', file)
  }
  if (input.value) {
    input.value.value = '' // permite enviar o mesmo arquivo de novo
  }
}
</script>

<template>
  <div
    class="dropzone"
    :class="{ dragging, disabled }"
    role="button"
    tabindex="0"
    @click="!disabled && input?.click()"
    @keydown.enter="!disabled && input?.click()"
    @dragover.prevent="dragging = !disabled"
    @dragleave="dragging = false"
    @drop.prevent="dragging = false; !disabled && pick($event.dataTransfer?.files)"
  >
    <input ref="input" type="file" accept=".zip,application/zip" hidden @change="pick(($event.target as HTMLInputElement).files)" />
    <strong>{{ busy ? 'Enviando…' : 'Arraste o .zip aqui' }}</strong>
    <span class="muted small">ou clique para escolher · vale a última submissão</span>
  </div>
</template>

<style scoped>
.dropzone {
  display: flex; flex-direction: column; align-items: center; gap: .25rem;
  padding: 1.4rem 1rem; border: 2px dashed var(--border); border-radius: var(--radius);
  cursor: pointer; text-align: center; transition: border-color .15s, background .15s;
}
.dropzone:hover, .dropzone.dragging { border-color: var(--accent); background: #4f9cf910; }
.dropzone.disabled { opacity: .5; cursor: not-allowed; }
</style>
