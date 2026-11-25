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
  page.on('console', (m) => { if (m.type() === 'error') errors.push('console: ' + m.text().slice(0, 300)); });

  await page.goto('http://localhost:3000/monitor/rule', { waitUntil: 'networkidle', timeout: 30000 });
  await page.waitForTimeout(2500);

  const editBtn = page.locator('button:has-text("编辑")').first();
  if (!(await editBtn.isVisible().catch(() => false))) {
    console.log('EDIT_BUTTON_NOT_FOUND');
    await page.screenshot({ path: path.join(__dirname, 'pages', 'monitor-rule-list.png') });
    console.log('ERRORS=' + (errors.length ? errors.slice(0, 8).join(' || ') : 'none'));
    await browser.close();
    return;
  }
  await editBtn.click();
  await page.waitForTimeout(3000);

  const dialogVisible = await page.locator('.el-dialog:visible').count();
  const dialogText = dialogVisible ? await page.locator('.el-dialog:visible').first().innerText().catch(() => '(READ FAIL)') : '(no dialog)';
  const bodyText = await page.locator('body').innerText();
  console.log('DIALOG_COUNT=' + dialogVisible);
  console.log('DIALOG_TEXT_HEAD=' + dialogText.slice(0, 500).replace(/\n/g, ' | '));
  await page.screenshot({ path: path.join(__dirname, 'pages', 'monitor-edit-after-click.png') });
  console.log('ERRORS=' + (errors.length ? errors.slice(0, 8).join(' || ') : 'none'));
  await browser.close();
}

main().catch((e) => { console.error('REPRO_ERROR: ' + e.message); process.exit(1); });
