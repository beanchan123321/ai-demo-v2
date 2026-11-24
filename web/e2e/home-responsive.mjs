// 首页多断点自适应核对：1280/1366/1440/1600/1920/2560 + 390
import { chromium } from 'playwright'
import { mkdirSync } from 'node:fs'

const OUT = '.artifacts/web/home'
mkdirSync(OUT, { recursive: true })

const breakpoints = [
  { w: 1280, h: 800, tag: '1280' },
  { w: 1366, h: 768, tag: '1366' },
  { w: 1440, h: 900, tag: '1440' },
  { w: 1600, h: 900, tag: '1600' },
  { w: 1920, h: 1080, tag: '1920' },
  { w: 2560, h: 1440, tag: '2560' },
  { w: 390, h: 844, tag: '390' }
]

const browser = await chromium.launch()
const page = await browser.newPage({ viewport: { width: 1920, height: 1080 } })
await page.goto('http://localhost:3010/login', { waitUntil: 'domcontentloaded' })
await page.locator('.el-input__inner').nth(0).fill('admin')
await page.locator('input[type=password]').fill('admin123')
await page.locator('.el-input__inner').nth(2).fill('ABCD')
await page.locator('.login-submit').click()
await page.waitForURL(/\/home/, { timeout: 20000 })
await page.waitForTimeout(1200)

const rows = []
for (const bp of breakpoints) {
  await page.setViewportSize({ width: bp.w, height: bp.h })
  await page.waitForTimeout(500)
  const m = await page.evaluate(() => {
    const rect = (s) => {
      const el = document.querySelector(s)
      if (!el) return null
      const r = el.getBoundingClientRect()
      return { x: +r.x.toFixed(1), y: +r.y.toFixed(1), w: +r.width.toFixed(1), h: +r.height.toFixed(1) }
    }
    const grid = document.querySelector('.dash-grid')
    const cards = [...document.querySelectorAll('.dash-link')].map((el) => {
      const r = el.getBoundingClientRect()
      return { w: Math.round(r.width), h: Math.round(r.height), y: Math.round(r.y) }
    })
    const overflowing = [...document.querySelectorAll('.content *')]
      .filter((el) => {
        const r = el.getBoundingClientRect()
        return r.width > 0 && r.right > window.innerWidth + 1
      })
      .slice(0, 5)
      .map((el) => el.className + '@' + Math.round(el.getBoundingClientRect().right))
    return {
      scrollWidth: document.documentElement.scrollWidth,
      innerWidth: window.innerWidth,
      sidebar: rect('.sidebar'),
      content: rect('.content'),
      gridCols: grid ? getComputedStyle(grid).gridTemplateColumns.split(' ').length : 0,
      gridColsRaw: grid ? getComputedStyle(grid).gridTemplateColumns : '',
      cardCount: cards.length,
      cardW: cards[0]?.w ?? 0,
      cardH: cards[0]?.h ?? 0,
      rows: new Set(cards.map((c) => c.y)).size,
      profileW: rect('.profile-table')?.w ?? 0,
      overflowing
    }
  })
  const overflowX = m.scrollWidth > m.innerWidth
  rows.push({ tag: bp.tag, ...m, overflowX })
  await page.screenshot({ path: `${OUT}/home-${bp.tag}.png`, fullPage: true })
}

for (const r of rows) {
  console.log(
    `${r.tag.padEnd(5)} scroll=${r.scrollWidth}/${r.innerWidth} sidebar=${r.sidebar?.w} content=${r.content?.w} ` +
    `cols=${r.gridCols} card=${r.cardW}x${r.cardH} rows=${r.rows} profile=${r.profileW} ` +
    `ovX=${r.overflowX} overflowing=${r.overflowing.length}`
  )
}
const fails = rows.filter((r) => r.overflowX || r.overflowing.length || r.cardW < 150)
console.log(fails.length ? 'RESULT FAIL: ' + fails.map((f) => f.tag).join(',') : 'RESULT PASS')
await browser.close()
