import { fileURLToPath, URL } from 'node:url'
import { cpSync, existsSync, rmSync } from 'node:fs'
import { defineConfig } from 'vitest/config'
import vue from '@vitejs/plugin-vue'
import tailwindcss from '@tailwindcss/vite'
import type { Plugin } from 'vite'

function pdfjsWasm(): Plugin {
  const source = fileURLToPath(new URL('./node_modules/pdfjs-dist/wasm', import.meta.url))
  const target = fileURLToPath(new URL('./public/pdfjs/wasm', import.meta.url))
  const copy = (): void => {
    if (!existsSync(source)) {
      return
    }
    rmSync(target, { recursive: true, force: true })
    cpSync(source, target, { recursive: true })
  }
  return {
    name: 'copy-pdfjs-wasm',
    buildStart: copy,
    configureServer: copy,
  }
}

export default defineConfig({
  plugins: [vue(), tailwindcss(), pdfjsWasm()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: 'http://localhost:8090',
        changeOrigin: true,
      },
    },
  },
  test: {
    environment: 'node',
    include: ['src/**/*.spec.ts'],
  },
})
