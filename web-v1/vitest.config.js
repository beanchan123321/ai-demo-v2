import { defineConfig, configDefaults } from 'vitest/config';
import vue from '@vitejs/plugin-vue';
import { fileURLToPath, URL } from 'node:url';

export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url))
    }
  },
  test: {
    environment: 'node',
    include: ['tests/unit/**/*.spec.js'],
    // AI 生成测试暂存区（vue-review gen-tests 产物，人工批准前不入正式测试）——用 vitest.gen.config.js 单独运行
    exclude: [...configDefaults.exclude, 'tests/unit/generated/**'],
    reporters: ['default']
  }
});
