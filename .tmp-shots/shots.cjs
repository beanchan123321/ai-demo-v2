const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');

const PAGES = [
  { name: 'dashboard', url: '/dashboard', desc: 'shell 首页' },
  { name: 'system-user', url: '/system/user', desc: 'admin-api 用户管理' },
  { name: 'system-micro-app', url: '/system/micro-app', desc: '微服务管理' },
  { name: 'warehouse-datasource', url: '/warehouse/datasource', desc: 'data-warehouse 数据源' },
  { name: 'bi-dashboard', url: '/bi/dashboard', desc: 'data-bi BI看板管理' },
  { name: 'monitor-rule', url: '/monitor/rule', desc: 'monitor 监控规则' },
  { name: 'log-operation', url: '/log/operation', desc: 'admin-log 操作日志' },
];

const SHOT_DIR = path.join(__dirname, 'pages');
fs.mkdirSync(SHOT_DIR, { recursive: true });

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

  for (const item of PAGES) {
    const page = await ctx.newPage();
    const errors = [];
    page.on('pageerror', (e) => errors.push('pageerror: ' + e.message));
    page.on('console', (m) => { if (m.type() === 'error') errors.push('console: ' + m.text().slice(0, 200)); });
    try {
      await page.goto('http://localhost:3000' + item.url, { waitUntil: 'networkidle', timeout: 30000 });
      await page.waitForTimeout(2500);
      const file = path.join(SHOT_DIR, item.name + '.png');
      await page.screenshot({ path: file, fullPage: false });
      const size = fs.statSync(file).size;
      const flag = size < 20000 ? '  << SMALL 可能白屏' : '';
      console.log('[OK] ' + item.name + '  url=' + page.url() + '  size=' + size + flag);
      if (errors.length) console.log('     errors: ' + errors.slice(0, 3).join(' ; '));
    } catch (e) {
      console.log('[FAIL] ' + item.name + '  url=' + page.url() + '  err=' + e.message);
    }
    await page.close();
  }
  await browser.close();
  console.log('DONE');
}

main().catch((e) => { console.error('ERROR: ' + e.message); process.exit(1); });
