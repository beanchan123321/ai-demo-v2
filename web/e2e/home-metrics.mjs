import { chromium } from 'playwright'

const browser = await chromium.launch()
const page = await browser.newPage({ viewport: { width: 1920, height: 1080 } })
await page.goto('http://localhost:3000/login', { waitUntil: 'domcontentloaded' })
await page.locator('input').first().fill('admin')
await page.locator('input[type=password]').fill('admin123')
await page.locator('.el-input__inner').nth(2).fill('ABCD')
await page.locator('.login-submit').click()
await page.waitForURL(/\/home/, { timeout: 20000 })
await page.waitForTimeout(900)

const m = await page.evaluate(() => {
  const cards = [...document.querySelectorAll('.home-card')].map((el) => {
    const r = el.getBoundingClientRect()
    const body = el.querySelector('.home-card__body')
    return {
      h: Math.round(r.height),
      bodyH: body ? Math.round(body.getBoundingClientRect().height) : null,
      minH: body ? getComputedStyle(body).minHeight : null,
      cls: el.className
    }
  })
  return { cards, dashCount: document.querySelectorAll('.dash-link').length }
})
console.log(JSON.stringify(m))
await browser.close()
