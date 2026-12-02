<script setup lang="ts">
import { ref } from 'vue'
import AppIcon from './ui/AppIcon.vue'

const props = withDefaults(defineProps<{ disabled?: boolean; busy?: boolean; action?: string }>(), { action: 'Enviar' })
const emit = defineEmits<{ file: [File] }>()

const dragging = ref(false)
const input = ref<HTMLInputElement | null>(null)

function pick(files: FileList | null | undefined) {
  const file = files?.[0]
  if (file && !props.disabled) {
    emit('file', file)
  }
  if (input.value) {
    input.value.value = '' // permite enviar o mesmo arquivo de novo
  }
}

function drop(event: DragEvent) {
  dragging.value = false
  pick(event.dataTransfer?.files)
}
</script>

<template>
  <div class="drop" :class="{ dragging, busy }" @dragover.prevent="dragging = !disabled" @dragleave="dragging = false" @drop.prevent="drop">
    <input ref="input" type="file" accept=".zip,application/zip" hidden tabindex="-1" @change="pick(($event.target as HTMLInputElement).files)" />
    <button type="button" :disabled="disabled" @click="input?.click()">
      <AppIcon :name="busy ? 'spinner' : 'upload'" :size="24" :class="{ spin: busy }" />
      <strong>{{ busy ? 'Enviando…' : dragging ? 'Solte o arquivo' : `${action} .zip` }}</strong>
      <span>Arraste aqui ou clique para escolher</span>
    </button>
  </div>
</template>

<style scoped>
button { width: 100%; display: grid; justify-items: center; gap: .3rem; padding: 1.5rem 1rem; font: inherit; color: var(--silver); background: var(--night); border: 1px dashed var(--line-2); border-radius: var(--r); cursor: pointer; transition: border-color var(--fast), background var(--fast); }
button .icon { color: var(--ember); margin-bottom: .25rem; }
strong { color: var(--white); font-weight: 600; }
button span { font-size: .875rem; color: var(--silver-2); }
button:hover:not(:disabled), .dragging button { border-color: var(--ember); border-style: solid; background: #ff7a1a0d; }
button:disabled { cursor: not-allowed; }
button:disabled:not(.busy *) strong, button:disabled:not(.busy *) .icon { color: var(--silver-2); }
</style>
