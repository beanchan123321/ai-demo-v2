const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');

async function main() {
  const browser = await chromium.launch({
    headless: true,
    executablePath: 'C:/Users/Administrator/AppData/Local/ms-playwright/chromium-1255/chrome-win64/chrome.exe',
  });
  const ctx = await browser.newContext({
    viewport: { width: 1600, height: 900 },
    deviceScaleFactor: 1.5,
    storageState: path.join(__dirname, 'storage-state.json'),
  });
  const page = await ctx.newPage();
  const errors = [];
  page.on('pageerror', (e) => errors.push('pageerror: ' + e.message));
  page.on('console', (m) => { if (m.type() === 'error') errors.push('console: ' + m.text().slice(0, 160)); });

  await page.goto('http://localhost:3000/bi/dashboard', { waitUntil: 'networkidle', timeout: 30000 });
  await page.waitForTimeout(2500);

  // 旧会议看板路由应已失效
  await page.goto('http://localhost:3000/bi/meeting-board', { waitUntil: 'networkidle', timeout: 30000 });
  await page.waitForTimeout(1500);
  console.log('OLD_ROUTE_URL=' + page.url());

  // 回列表页点第一个编辑入口
  await page.goto('http://localhost:3000/bi/dashboard', { waitUntil: 'networkidle', timeout: 30000 });
  await page.waitForTimeout(2000);
  const editBtn = page.locator('button:has-text("编辑")').first();
  if (await editBtn.isVisible().catch(() => false)) {
    await editBtn.click();
    await page.waitForTimeout(3000);
    console.log('EDITOR_URL=' + page.url());
    const bodyText = await page.locator('body').innerText();
    for (const kw of ['会议组件', '终端组件', '会议室组件', 'MCU组件']) {
      console.log('WIDGET_' + kw + '=' + (bodyText.includes(kw) ? 'STILL_PRESENT' : 'REMOVED'));
    }
    await page.screenshot({ path: path.join(__dirname, 'pages', 'smoke-editor.png'), fullPage: false });
  } else {
    console.log('EDIT_BUTTON_NOT_FOUND (列表页可能无看板数据或按钮文案不同)');
    await page.screenshot({ path: path.join(__dirname, 'pages', 'smoke-list.png'), fullPage: false });
  }
  console.log('ERRORS=' + (errors.length ? errors.slice(0, 5).join(' | ') : 'none'));
  await browser.close();
}

main().catch((e) => { console.error('SMOKE_ERROR: ' + e.message); process.exit(1); });
