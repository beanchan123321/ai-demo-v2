import { defineConfig, devices } from '@playwright/test';

// v2 E2E：目标地址通过 E2E_BASE_URL 注入，默认走本地 8080
export default defineConfig({
  testDir: './tests',
  timeout: 60_000,
  expect: { timeout: 10_000 },
  retries: 1,
  workers: 1,
  reporter: [
    ['list'],
    ['html', { outputFolder: '../../.artifacts/playwright-report', open: 'never' }]
  ],
  // 产物统一进 .artifacts/（已 gitignore），根目录只留源码与配置
  outputDir: '../../.artifacts/test-results',
  use: {
    baseURL: process.env.E2E_BASE_URL || 'http://localhost:8080',
    trace: 'on-first-retry',
    screenshot: 'only-on-failure',
    video: 'retain-on-failure'
  },
  projects: [
    { name: 'chromium', use: { ...devices['Desktop Chrome'] } }
  ]
});
