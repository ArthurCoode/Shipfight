<script setup lang="ts">
import AppIcon from './AppIcon.vue'

defineProps<{ text: string }>()
defineEmits<{ retry: [] }>()
</script>

<template>
  <div class="alert bad" role="alert">
    <AppIcon name="alert" />
    <span class="stack" style="gap: .6rem; align-items: flex-start">
      {{ text }}
      <button class="btn sm" type="button" @click="$emit('retry')"><AppIcon name="loop" :size="16" /> Tentar de novo</button>
    </span>
  </div>
</template>
