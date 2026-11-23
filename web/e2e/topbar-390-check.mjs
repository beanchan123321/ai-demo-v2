// 顶栏在 390 视口不得横向溢出（shell 布局基线）
import { chromium } from 'playwright'

const routes = ['/home', '/system/user', '/system/micro-app', '/bi/dashboard', '/warehouse/datasource', '/log/operation']

const browser = await chromium.launch()
const ctx = await browser.newContext({ viewport: { width: 1920, height: 1080 } })
const page = await ctx.newPage()

await page.goto('http://localhost:3000/login', { waitUntil: 'domcontentloaded' })
await page.waitForSelector('.login-brand', { timeout: 20000 })
await page.locator('.el-input__inner').nth(0).fill('admin')
await page.locator('input[type=password]').fill('admin123')
await page.locator('.el-input__inner').nth(2).fill('ABCD')
await page.locator('.login-submit').click()
await page.waitForURL(/\/home/, { timeout: 20000 })

const rows = []
for (const route of routes) {
  await page.setViewportSize({ width: 390, height: 844 })
  await page.goto('http://localhost:3000' + route, { waitUntil: 'domcontentloaded' })
  await page.waitForTimeout(1800)
  const m = await page.evaluate(() => {
    const rect = (s) => {
      const el = document.querySelector(s)
      if (!el) return null
      const r = el.getBoundingClientRect()
      return { x: Math.round(r.x), right: Math.round(r.right), w: Math.round(r.width) }
    }
    return {
      url: location.pathname,
      scrollWidth: document.documentElement.scrollWidth,
      innerWidth: window.innerWidth,
      topbar: rect('.topbar'),
      right: rect('.topbar__right'),
      crumb: rect('.crumb'),
      launcherVisible: !!document.querySelector('.icon-btn--launcher') && getComputedStyle(document.querySelector('.icon-btn--launcher')).display !== 'none'
    }
  })
  rows.push({ route, ...m })
}

console.log('TOPBAR390 ' + JSON.stringify(rows, null, 1))
const bad = rows.filter((r) => r.scrollWidth > r.innerWidth || (r.right && r.right > r.innerWidth))
console.log(bad.length === 0 ? 'OVERFLOW_OK none' : 'OVERFLOW_BAD ' + JSON.stringify(bad))

await page.setViewportSize({ width: 390, height: 844 })
await page.goto('http://localhost:3000/system/user', { waitUntil: 'domcontentloaded' })
await page.waitForTimeout(600)
await page.screenshot({ path: '.artifacts/web/figma-audit/topbar-390.png' })

await browser.close()
