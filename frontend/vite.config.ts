import react from '@vitejs/plugin-react'
import { defineConfig } from 'vitest/config'

// Le navigateur ne parle qu'au serveur Vite (même origine) : l'en-tête Origin recopié vers le gateway n'a pas de
// sens et ferait refuser (403 CORS) toute page ouverte par une adresse absente de CORS_ALLOWED_ORIGINS, par
// exemple l'adresse réseau du PC depuis un téléphone. Le gateway garde sa liste stricte pour les appels directs.
const gateway = {
  target: 'http://localhost:8080',
  configure: (proxy: {
    on: (event: 'proxyReq', listener: (req: { removeHeader(name: string): void }) => void) => void
  }) => proxy.on('proxyReq', (proxyReq) => proxyReq.removeHeader('origin')),
}

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  build: {
    sourcemap: false,
  },
  server: {
    port: 5173,
    proxy: {
      '/api': gateway,
      '/healthz': gateway,
    },
  },
  test: {
    environment: 'jsdom',
    restoreMocks: true,
  },
})
