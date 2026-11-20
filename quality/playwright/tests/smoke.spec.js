import { test, expect } from '@playwright/test';

const healthPath = process.env.E2E_HEALTH_PATH || '/actuator/health';

test.describe('ai-demo-v2 冒烟', () => {
  test('健康检查接口可访问', async ({ request }) => {
    const response = await request.get(healthPath);
    expect(response.status(), `健康检查返回 ${response.status()}`).toBeLessThan(500);
  });

  test('首页可打开', async ({ page }) => {
    const response = await page.goto('/', { waitUntil: 'domcontentloaded' });
    expect(response === null || response.status() < 500).toBeTruthy();
    await expect(page).toHaveTitle(/.+/);
  });
});
