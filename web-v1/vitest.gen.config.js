import { defineConfig } from 'vitest/config';
import vue from '@vitejs/plugin-vue';
import { fileURLToPath, URL } from 'node:url';

// AI 生成测试（vue-review gen-tests）专用运行配置：只收集 tests/unit/generated/ 下用例。
// 与主配置 vitest.config.js 互斥（主配置 exclude generated/），确保未批准测试不混入 npm run test。
// 批准流程见 docs/11-quality-platform/12-vue-logic-review.md §5。
export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url))
    }
  },
  test: {
    environment: 'node',
    include: ['tests/unit/generated/**/*.spec.js'],
    reporters: ['default']
  }
});
