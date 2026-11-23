import { chromium } from 'playwright'

const browser = await chromium.launch()
const page = await browser.newPage({ viewport: { width: 1920, height: 1080 } })
await page.goto('http://localhost:3000/login', { waitUntil: 'domcontentloaded' })
await page.waitForSelector('.login-brand', { timeout: 20000 })
await page.locator('.el-input__inner').nth(0).fill('admin')
await page.locator('input[type=password]').fill('admin123')
await page.locator('.el-input__inner').nth(2).fill('ABCD')
await page.locator('.login-submit').click()
await page.waitForURL(/\/home/, { timeout: 20000 })
await page.goto('http://localhost:3000/system/role-group', { waitUntil: 'domcontentloaded' })
await page.waitForTimeout(3000)
const info = await page.evaluate(() => {
  const tables = [...document.querySelectorAll('.el-table')].map((t) => ({
    cls: t.className,
    rows: t.querySelectorAll('tbody tr').length,
    cols: t.querySelectorAll('thead th').length
  }))
  return {
    h1: [...document.querySelectorAll('h1,h2,h3,.page-title,.page-head__title,.page-header__title')].map((e) => e.textContent.trim()).slice(0, 5),
    tables,
    tableCount: document.querySelectorAll('.el-table').length,
    bodyText: document.body.innerText.slice(0, 300)
  }
})
console.log('PROBE ' + JSON.stringify(info, null, 1))
await browser.close()
