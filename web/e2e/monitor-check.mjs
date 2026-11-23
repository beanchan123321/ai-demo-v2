// 监控微应用：渲染、行数、390 溢出、控制台错误
import { chromium } from 'playwright'

const routes = ['/monitor/rule', '/monitor/channel', '/monitor/alert', '/monitor/history', '/monitor/log']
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

const out = []
for (const path of routes) {
  await page.setViewportSize({ width: 1920, height: 1080 })
  await page.goto('http://localhost:3000' + path, { waitUntil: 'domcontentloaded' })
  await page.waitForTimeout(2500)
  const desktop = await page.evaluate(() => ({
    heading: [...document.querySelectorAll('h1,h2,.page-title,.page-head__title')].map((e) => e.textContent.trim())[0] || null,
    tables: document.querySelectorAll('.el-table').length,
    rows: document.querySelectorAll('.el-table tbody tr').length,
    headH: Math.round(document.querySelector('.el-table thead th')?.getBoundingClientRect().height || 0),
    empty: !!document.querySelector('.el-table__empty-text')
  }))
  await page.screenshot({ path: '.artifacts/web/figma-audit/monitor' + path.replace(/\//g, '-') + '-1920.png', fullPage: true })
  await page.setViewportSize({ width: 390, height: 844 })
  await page.waitForTimeout(800)
  const mobile = await page.evaluate(() => ({ scrollWidth: document.documentElement.scrollWidth }))
  await page.screenshot({ path: '.artifacts/web/figma-audit/monitor' + path.replace(/\//g, '-') + '-390.png', fullPage: true })
  out.push({ path, desktop, mobile })
}
console.log('MONITOR ' + JSON.stringify(out, null, 1))
console.log('CONSOLE_ERRORS ' + JSON.stringify(errors.slice(0, 8)))
await browser.close()
