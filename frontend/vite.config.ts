import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

export default defineConfig({
  plugins: [react()],
  server: {
    port: 3000,
    strictPort: true,
    proxy: {
      '/api/health': {
        target: 'http://127.0.0.1:8080',
        rewrite: () => '/actuator/health',
      },
      '/api': 'http://127.0.0.1:8080',
    },
  },
})
