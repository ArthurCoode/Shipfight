<script setup lang="ts">
import AppIcon, { type IconName } from './AppIcon.vue'

defineProps<{ icon: IconName; title: string; text?: string }>()
</script>

<template>
  <div class="empty">
    <AppIcon :name="icon" :size="22" />
    <strong>{{ title }}</strong>
    <p v-if="text" class="muted small">{{ text }}</p>
    <slot />
  </div>
</template>

<style scoped>
.empty { display: flex; flex-direction: column; align-items: flex-start; gap: .5rem; padding: 1.25rem; border: 1px dashed var(--line-2); border-radius: var(--r); }
.empty .icon { color: var(--silver-2); }
strong { color: var(--white); font-weight: 600; }
p { max-width: 52ch; }
.empty :deep(.btn) { margin-top: .5rem; }
</style>
