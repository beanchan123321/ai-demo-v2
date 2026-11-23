import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import { federation } from '@module-federation/vite'
import { fileURLToPath, URL } from 'node:url'
import { mockApiPlugin } from '../../mock/vite-plugin-mock.js'

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, fileURLToPath(new URL('../..', import.meta.url)), '')
  const useMock = env.VITE_USE_MOCK !== 'false'
  const target = env.VITE_PROXY_TARGET || 'http://localhost:8080'

  return {
    plugins: [
      vue(),
      ...(useMock ? [mockApiPlugin()] : []),
      federation({
        name: 'shell',
        filename: 'remoteEntry.js',
        remotes: [],
        shared: {
          vue: { singleton: true, requiredVersion: false },
          'vue-router': { singleton: true, requiredVersion: false },
          pinia: { singleton: true, requiredVersion: false },
          'element-plus': { singleton: true, requiredVersion: false },
          '@element-plus/icons-vue': { singleton: true, requiredVersion: false }
        }
      })
    ],
    resolve: {
      alias: {
        '@': fileURLToPath(new URL('./src', import.meta.url)),
        '@shared': fileURLToPath(new URL('../../packages/shared/src', import.meta.url))
      }
    },
    envDir: fileURLToPath(new URL('../..', import.meta.url)),
    server: {
      port: 3000,
      strictPort: true,
      proxy: {
        '/micro/admin-api': { target: 'http://localhost:3002', changeOrigin: true },
        '/micro/admin-log': { target: 'http://localhost:3003', changeOrigin: true },
        '/micro/data-warehouse': { target: 'http://localhost:3004', changeOrigin: true },
        '/micro/data-bi': { target: 'http://localhost:3005', changeOrigin: true },
        '/micro/monitor': { target: 'http://localhost:3006', changeOrigin: true },
        ...(useMock ? {} : { '/api': { target, changeOrigin: true } })
      }
    },
    build: {
      target: 'esnext',
      chunkSizeWarningLimit: 1500,
      cssMinify: 'esbuild'
    }
  }
})
