import { onUnmounted, ref, type Ref, watchEffect } from 'vue'
import type { ServerClock } from './serverClock'

/**
 * "Agora no servidor" como valor reativo, atualizado a cada 250 ms. Só redesenha a tela: o valor
 * em si vem sempre do {@link ServerClock}, que não depende do relógio do sistema.
 */
export function useServerNow(clock: Ref<ServerClock | null>): Ref<number> {
  const now = ref(clock.value?.now() ?? 0)
  const update = () => {
    if (clock.value) {
      now.value = clock.value.now()
    }
  }
  const timer = setInterval(update, 250)
  watchEffect(update) // relógio novo (novo snapshot) → atualiza na hora
  onUnmounted(() => clearInterval(timer))
  return now
}
