const { chromium } = require('playwright');
const path = require('path');

async function main() {
  const browser = await chromium.launch({
    headless: true,
    executablePath: 'C:/Users/Administrator/AppData/Local/ms-playwright/chromium-1255/chrome-win64/chrome.exe',
  });
  const ctx = await browser.newContext({
    viewport: { width: 1600, height: 900 },
    storageState: path.join(__dirname, 'storage-state.json'),
  });
  const page = await ctx.newPage();
  const errors = [];
  page.on('pageerror', (e) => errors.push('pageerror: ' + e.message.slice(0, 300)));
  page.on('console', (m) => { if (m.type() === 'error') errors.push('console: ' + m.text().slice(0, 300)); });
  page.on('response', (r) => { if (r.status() >= 400) errors.push('http ' + r.status() + ' ' + r.url().slice(0, 120)); });
  await page.goto('http://localhost:3000/system/config', { waitUntil: 'networkidle', timeout: 30000 });
  await page.waitForTimeout(3000);
  const text = await page.locator('body').innerText();
  console.log('URL=' + page.url());
  console.log('TEXT=' + text.replace(/\s+/g, ' ').slice(0, 400));
  console.log('ERRORS=' + (errors.length ? errors.slice(0, 10).join('\n') : 'none'));
  await browser.close();
}

main().catch((e) => { console.error('ERR: ' + e.message); process.exit(1); });
