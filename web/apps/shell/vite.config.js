import { defineConfig, loadEnv } from 'vite';
import vue from '@vitejs/plugin-vue';
import { federation } from '@module-federation/vite';
import { fileURLToPath, URL } from 'node:url';

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, fileURLToPath(new URL('../..', import.meta.url)), '');
  const target = env.VITE_PROXY_TARGET || 'http://127.0.0.1:18081';

  return {
    plugins: [
      vue(),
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
        '/micro/kb': { target: 'http://localhost:3007', changeOrigin: true },
        '/micro/agent': { target: 'http://localhost:3008', changeOrigin: true },
        '/micro/ontology': { target: 'http://localhost:3009', changeOrigin: true },
        '/api': { target, changeOrigin: false }
      }
    },
    build: {
      target: 'esnext',
      chunkSizeWarningLimit: 1500,
      cssMinify: 'esbuild'
    }
  };
});
