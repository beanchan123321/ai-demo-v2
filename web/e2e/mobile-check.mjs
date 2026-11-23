import { chromium } from 'playwright'

const browser = await chromium.launch()
const page = await browser.newPage({ viewport: { width: 390, height: 844 } })
await page.goto('http://localhost:3000/login', { waitUntil: 'domcontentloaded' })
await page.locator('input').first().fill('admin')
await page.locator('input[type=password]').fill('admin123')
await page.locator('.el-input__inner').nth(2).fill('ABCD')
await page.locator('.login-submit').click()
await page.waitForURL(/\/home/, { timeout: 20000 })
await page.waitForTimeout(900)

const measure = await page.evaluate(() => {
  const rect = (sel) => {
    const el = document.querySelector(sel)
    if (!el) return null
    const r = el.getBoundingClientRect()
    return { w: Math.round(r.width), h: Math.round(r.height) }
  }
  return {
    sidebar: rect('aside.sidebar'),
    content: rect('main.content'),
    docScrollWidth: document.documentElement.scrollWidth
  }
})

console.log(JSON.stringify(measure))
await page.screenshot({ path: '.artifacts/web/figma-audit/home-mobile.png' })
await browser.close()
