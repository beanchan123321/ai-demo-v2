import { chromium } from 'playwright'

const browser = await chromium.launch()
const page = await browser.newPage({ viewport: { width: 1920, height: 1080 } })
await page.goto('http://localhost:3000/login', { waitUntil: 'domcontentloaded' })
await page.locator('input').first().fill('admin')
await page.locator('input[type=password]').fill('admin123')
await page.locator('.el-input__inner').nth(2).fill('ABCD')
await page.locator('.login-submit').click()
await page.waitForURL(/\/home/, { timeout: 20000 })
await page.waitForTimeout(1200)

const m = await page.evaluate(() => {
  const box = (sel) => {
    const el = document.querySelector(sel)
    if (!el) return null
    const r = el.getBoundingClientRect()
    const s = getComputedStyle(el)
    return {
      x: Math.round(r.x), y: Math.round(r.y),
      w: Math.round(r.width), h: Math.round(r.height),
      bg: s.backgroundColor, color: s.color, radius: s.borderRadius,
      border: s.borderColor, font: s.fontSize + '/' + s.fontWeight
    }
  }
  const cards = [...document.querySelectorAll('.home-card')].map((el) => {
    const r = el.getBoundingClientRect()
    const head = el.querySelector('.home-card__header')
    return { h: Math.round(r.height), y: Math.round(r.y), headH: head ? Math.round(head.getBoundingClientRect().height) : null }
  })
  const dash = document.querySelector('.dash-link')
  const dr = dash ? dash.getBoundingClientRect() : null
  const cells = [...document.querySelectorAll('.cell')].slice(0, 4).map((el) => {
    const r = el.getBoundingClientRect()
    const s = getComputedStyle(el)
    return { w: Math.round(r.width), h: Math.round(r.height), bg: s.backgroundColor, font: s.fontSize + '/' + s.fontWeight, color: s.color }
  })
  return {
    sidebar: box('.sidebar'),
    topbar: box('.topbar'),
    content: box('.content'),
    brand: box('.brand'),
    navItem: box('.nav__item'),
    navGroup: box('.nav__group-title'),
    crumb: box('.crumb'),
    cards,
    dash: dr ? { w: Math.round(dr.width), h: Math.round(dr.height), thumbH: Math.round(document.querySelector('.dash-link__thumb').getBoundingClientRect().height) } : null,
    dashCount: document.querySelectorAll('.dash-link').length,
    gridCols: getComputedStyle(document.querySelector('.dash-grid')).gridTemplateColumns,
    cells
  }
})
console.log(JSON.stringify(m, null, 2))
await page.screenshot({ path: '.artifacts/web/figma-audit/home-1920.png', fullPage: true })

await page.setViewportSize({ width: 390, height: 844 })
await page.waitForTimeout(500)
const narrow = await page.evaluate(() => ({
  sidebar: Math.round(document.querySelector('.sidebar').getBoundingClientRect().width),
  docScrollWidth: document.documentElement.scrollWidth,
  innerWidth: window.innerWidth
}))
console.log(JSON.stringify({ narrow }))
await page.screenshot({ path: '.artifacts/web/figma-audit/home-390.png', fullPage: true })
await browser.close()

