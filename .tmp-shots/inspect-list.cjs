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
  await page.goto('http://localhost:3000/bi/dashboard', { waitUntil: 'networkidle', timeout: 30000 });
  await page.waitForTimeout(2500);
  const text = await page.locator('body').innerText();
  console.log(text.slice(0, 1500).replace(/\n+/g, ' | '));
  await browser.close();
}

main().catch((e) => { console.error('ERR: ' + e.message); process.exit(1); });
