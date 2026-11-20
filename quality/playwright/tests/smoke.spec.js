import { test, expect } from '@playwright/test';

const healthPath = process.env.E2E_HEALTH_PATH || '/actuator/health';

test.describe('ai-demo-v2 冒烟', () => {
  test('AC-HEALTH 健康检查精确返回 200 和 UP', async ({ request }) => {
    const response = await request.get(healthPath);
    expect(response.status(), `健康检查返回 ${response.status()}`).toBe(200);
    expect(response.headers()['content-type']).toMatch(/^application\/(?:json|[\w.-]+\+json)(?:;|$)/i);
    const body = await response.json();
    expect(body.status, '健康状态必须为 UP').toBe('UP');
  });

  test('首页可打开', async ({ page }) => {
    const response = await page.goto('/', { waitUntil: 'domcontentloaded' });
    expect(response === null || response.status() < 500).toBeTruthy();
    await expect(page).toHaveTitle(/.+/);
  });
});
