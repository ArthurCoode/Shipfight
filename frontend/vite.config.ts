/// <reference types="vitest/config" />
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// Em dev, o Vite encaminha /api para a API: front e API ficam na MESMA origem, então o cookie
// de sessão e o SSE funcionam sem CORS (seções 5 e 15). Porta da API: VITE_API_TARGET.
const apiTarget = process.env.VITE_API_TARGET ?? 'http://localhost:8080'

export default defineConfig({
  plugins: [vue()],
  server: {
    port: 5173,
    // Piloto por túnel (docs/pilot.md): VITE_ALLOWED_HOSTS=.trycloudflare.com. Sem a variável, só localhost.
    allowedHosts: process.env.VITE_ALLOWED_HOSTS?.split(','),
    proxy: {
      '/api': { target: apiTarget, changeOrigin: false },
    },
  },
  // Fonte pequena embutida como data: seria barrada pelo CSP de produção (default-src 'self').
  build: { assetsInlineLimit: 0 },
  test: {
    environment: 'jsdom',
    include: ['src/**/*.spec.ts'],
  },
})
