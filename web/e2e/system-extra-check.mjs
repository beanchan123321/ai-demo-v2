// 角色组管理 / 系统消息：渲染、列表数据、390 溢出、控制台错误
import { chromium } from 'playwright'

const browser = await chromium.launch()
const page = await browser.newPage({ viewport: { width: 1920, height: 1080 } })
const errors = []
page.on('console', (m) => {
  if (m.type() === 'error') errors.push(m.text())
})
page.on('pageerror', (e) => errors.push('pageerror: ' + e.message))

await page.goto('http://localhost:3000/login', { waitUntil: 'domcontentloaded' })
await page.waitForSelector('.login-brand', { timeout: 20000 })
await page.locator('.el-input__inner').nth(0).fill('admin')
await page.locator('input[type=password]').fill('admin123')
await page.locator('.el-input__inner').nth(2).fill('ABCD')
await page.locator('.login-submit').click()
await page.waitForURL(/\/home/, { timeout: 20000 })

const result = {}
for (const [name, path] of [['roleGroup', '/system/role-group'], ['message', '/system/message']]) {
  await page.setViewportSize({ width: 1920, height: 1080 })
  await page.goto('http://localhost:3000' + path, { waitUntil: 'domcontentloaded' })
  await page.waitForTimeout(1500)
  // 微应用首次加载 + 列表接口返回后再量，避免把「加载中」当成空表
  await page
    .waitForFunction(
      () =>
        document.querySelectorAll('.el-table__body tbody tr').length > 0 ||
        !!document.querySelector('.el-table__empty-text'),
      null,
      { timeout: 8000 }
    )
    .catch(() => {})
  await page.waitForTimeout(300)
  const desktop = await page.evaluate(() => ({
    title: document.querySelector('.page-title, .page-head__title, h1, h2')?.textContent?.trim() || null,
    rows: document.querySelectorAll('.el-table__body tbody tr').length,
    headH: Math.round(document.querySelector('.el-table__header-wrapper th')?.getBoundingClientRect().height || 0),
    empty: !!document.querySelector('.el-table__empty-text')
  }))
  await page.screenshot({ path: '.artifacts/web/figma-audit/' + name + '-1920.png', fullPage: true })

  await page.setViewportSize({ width: 390, height: 844 })
  await page.waitForTimeout(600)
  const mobile = await page.evaluate(() => ({
    scrollWidth: document.documentElement.scrollWidth,
    innerWidth: window.innerWidth
  }))
  await page.screenshot({ path: '.artifacts/web/figma-audit/' + name + '-390.png', fullPage: true })
  result[name] = { desktop, mobile }
}

console.log('EXTRA ' + JSON.stringify(result, null, 1))
console.log('CONSOLE_ERRORS ' + JSON.stringify(errors.filter((e) => !e.includes('monitor')).slice(0, 6)))
await browser.close()
