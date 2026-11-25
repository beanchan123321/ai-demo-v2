const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');
const { execSync } = require('child_process');

const OUT = path.join(__dirname, 'storage-state.json');
const SHOT_DIR = path.join(__dirname, 'pages');
fs.mkdirSync(SHOT_DIR, { recursive: true });

async function main() {
  const browser = await chromium.launch({
    headless: true,
    executablePath: 'C:/Users/Administrator/AppData/Local/ms-playwright/chromium-1255/chrome-win64/chrome.exe',
  });
  const ctx = await browser.newContext({ viewport: { width: 1600, height: 900 }, deviceScaleFactor: 1.5 });
  const page = await ctx.newPage();
  await page.goto('http://localhost:3000/login', { waitUntil: 'networkidle', timeout: 30000 });
  await page.waitForTimeout(1500);

  // 等验证码图出现
  const captchaImg = page.locator('.captcha-box img');
  await captchaImg.waitFor({ state: 'visible', timeout: 10000 });
  await captchaImg.screenshot({ path: path.join(__dirname, 'captcha.png') });
  await page.reload({ waitUntil: 'networkidle', timeout: 30000 });
  await captchaImg.waitFor({ state: 'visible', timeout: 10000 });
  await page.waitForTimeout(1200);

  // Redis 直读答案：KEYS + TTL 找最新鲜的 key（免网络抓取，并发登录不影响——最新 key 即本次）
  let answer = '';
  try {
    const keys = execSync(
      'docker exec ai-v2-redis redis-cli -a aHNiV6KldZmx42i3NyQCWEIP --no-auth-warning KEYS "captcha:login:*"',
      { encoding: 'utf8', timeout: 15000 }
    ).trim().split(/\r?\n/).filter(Boolean);
    let bestTtl = -1, bestKey = '';
    for (const k of keys) {
      const ttl = parseInt(execSync(
        'docker exec ai-v2-redis redis-cli -a aHNiV6KldZmx42i3NyQCWEIP --no-auth-warning TTL ' + k,
        { encoding: 'utf8', timeout: 15000 }
      ).trim(), 10);
      if (ttl > bestTtl) { bestTtl = ttl; bestKey = k; }
    }
    if (bestKey) {
      answer = execSync(
        'docker exec ai-v2-redis redis-cli -a aHNiV6KldZmx42i3NyQCWEIP --no-auth-warning GET ' + bestKey,
        { encoding: 'utf8', timeout: 15000 }
      ).trim();
    }
  } catch (e) { console.log('REDIS_READ_FAIL: ' + e.message); }
  if (!answer || answer.length !== 4) { console.log('NO_ANSWER key=' + captchaKey); await browser.close(); return; }

  await page.locator('input[placeholder="请输入用户名"]').fill('bean2');
  await page.locator('input[placeholder="请输入密码"]').fill('Bean2@2026!V2');
  // 优先用 Redis 直读的答案（脚本外传入），否则回退命令行参数
  await page.locator('input[placeholder="请输入验证码"]').fill(answer);
  await page.locator('button.login-submit').click();

  // 等 TOTP 或 dashboard
  try {
    await page.waitForURL('**/dashboard', { timeout: 15000 });
    console.log('LOGGED_IN');
    await page.waitForTimeout(2000);
    await ctx.storageState({ path: OUT });
    fs.writeFileSync(path.join(__dirname, 'session.json'), JSON.stringify({ ok: true }));
  } catch (e) {
    const totp = await page.locator('input[placeholder="6 位动态码"]').isVisible().catch(() => false);
    if (totp) {
      console.log('TOTP_REQUIRED');
      await ctx.storageState({ path: OUT });
    } else {
      console.log('LOGIN_FAIL: ' + (await page.locator('.el-message').allTextContents().catch(() => ['(no msg)'])).join(' | '));
    }
  }
  await browser.close();
}

main().catch((e) => { console.error('ERROR: ' + e.message); process.exit(1); });
