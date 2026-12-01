import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

const CSP = "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; " +
  "font-src 'self'; connect-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none'"

export default defineConfig({
  plugins: [react(), tailwindcss()],
  // dev server: API calls go to Spring Boot on 8080
  server: { proxy: { '/api': 'http://localhost:8080' } },
  preview: { headers: { 'Content-Security-Policy': CSP } },
  build: { chunkSizeWarningLimit: 800 },
})
