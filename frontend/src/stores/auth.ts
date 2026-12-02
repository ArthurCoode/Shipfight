import { defineStore } from 'pinia'
import { ref } from 'vue'
import { ApiError, api } from '../api/http'
import type { User } from '../api/types'

export const useAuthStore = defineStore('auth', () => {
  const user = ref<User | null>(null)
  const loaded = ref(false)

  /** Descobre se já existe sessão (recarregar a página não desloga). */
  async function load() {
    try {
      user.value = await api.get<User>('/api/me')
    } catch (error) {
      if (!(error instanceof ApiError && error.status === 401)) {
        throw error
      }
      user.value = null
    } finally {
      loaded.value = true
    }
  }

  async function login(email: string, password: string) {
    user.value = await api.post<User>('/api/auth/login', { email, password })
  }

  async function register(email: string, displayName: string, password: string, inviteCode?: string) {
    await api.post<User>('/api/auth/register', { email, displayName, password, inviteCode: inviteCode?.trim() || undefined })
    await login(email, password)
  }

  async function logout() {
    await api.post('/api/auth/logout')
    user.value = null
  }

  return { user, loaded, load, login, register, logout }
})
