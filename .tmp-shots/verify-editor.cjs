const { chromium } = require('playwright');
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
  await page.waitForTimeout(2000);
  const bodyText = await page.locator('body').innerText();
  console.log('MENU_MEETING=' + (bodyText.includes('会议看板') ? 'STILL_PRESENT' : 'REMOVED'));
  const ownCard = page.locator('.card-item').filter({ hasText: 'smoke-editor-check' }).first();
  if (await ownCard.isVisible().catch(() => false)) {
    await ownCard.locator('button').first().click();
    await page.waitForTimeout(4000);
    console.log('EDITOR_URL=' + page.url());
    const editorText = await page.locator('body').innerText();
    for (const kw of ['会议组件', '终端组件', '会议室组件', 'MCU组件']) {
      console.log('WIDGET_' + kw + '=' + (editorText.includes(kw) ? 'STILL_PRESENT' : 'REMOVED'));
    }
    await page.screenshot({ path: path.join(__dirname, 'pages', 'smoke-editor.png'), fullPage: false });
  }
  else { console.log('OWN_CARD_NOT_FOUND'); }
  console.log('ERRORS=' + (errors.length ? errors.slice(0, 5).join(' | ') : 'none'));
  await browser.close();
}

main().catch((e) => { console.error('ERR: ' + e.message); process.exit(1); });
