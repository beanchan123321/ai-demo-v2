import { chromium } from 'playwright'
import { mkdirSync } from 'node:fs'
import path from 'node:path'

const BASE = process.env.BASE_URL || 'http://localhost:3000'
const OUT = path.resolve('.artifacts/web/figma-audit')
mkdirSync(OUT, { recursive: true })

const routes = [
  ['home', '/home'],
  ['system-user', '/system/user'],
  ['system-role', '/system/role'],
  ['system-menu', '/system/menu'],
  ['system-permission', '/system/permission'],
  ['system-dept', '/system/dept'],
  ['system-config', '/system/config'],
  ['system-micro-app', '/system/micro-app'],
  ['log-operation', '/log/operation'],
  ['log-exception', '/log/exception'],
  ['log-access', '/log/access'],
  ['warehouse-datasource', '/warehouse/datasource'],
  ['warehouse-dataset', '/warehouse/dataset'],
  ['warehouse-sync', '/warehouse/sync'],
  ['warehouse-materialized', '/warehouse/materialized'],
  ['bi-dashboard', '/bi/dashboard'],
  ['bi-template', '/bi/template']
]

const browser = await chromium.launch()
const page = await browser.newPage({ viewport: { width: 1920, height: 1080 } })
const errors = []
page.on('console', (msg) => { if (msg.type() === 'error') errors.push(msg.text()) })
page.on('pageerror', (err) => errors.push(String(err)))

await page.goto(BASE + '/login', { waitUntil: 'domcontentloaded' })
await page.locator('input').first().fill('admin')
await page.locator('input[type=password]').fill('admin123')
await page.locator('.el-input__inner').nth(2).fill('ABCD')
await page.locator('.login-submit').click()
await page.waitForURL(/\/home/, { timeout: 20000 })
await page.waitForTimeout(800)

const results = []
for (const [name, route] of routes) {
  errors.length = 0
  await page.goto(BASE + route, { waitUntil: 'domcontentloaded' })
  await page.waitForTimeout(1200)
  const m = await page.evaluate(() => {
    const box = (sel) => {
      const el = document.querySelector(sel)
      if (!el) return null
      const r = el.getBoundingClientRect()
      return { w: Math.round(r.width), h: Math.round(r.height), top: Math.round(r.top) }
    }
    const cs = (sel, prop) => {
      const el = document.querySelector(sel)
      return el ? getComputedStyle(el)[prop] : null
    }
    const cards = [...document.querySelectorAll('.panel-card')].map((el) => {
      const r = el.getBoundingClientRect()
      return { cls: el.className.split(' ').slice(0, 2).join('.'), h: Math.round(r.height) }
    })
    return {
      sidebar: box('aside.sidebar'),
      topbar: box('header.topbar'),
      contentPad: [cs('main.content', 'paddingTop'), cs('main.content', 'paddingLeft')],
      pageHeader: box('.page-header'),
      aiBar: box('.ai-ask'),
      filterBar: box('.filter-bar'),
      cards,
      statCount: document.querySelectorAll('.stat-card, .kpi-card, [class*="stat-card"]').length,
      title: document.querySelector('.page-header__title')?.textContent?.trim() || null
    }
  })
  results.push({ name, route, ...m, errors: [...errors] })
  await page.screenshot({ path: path.join(OUT, name + '.png'), fullPage: false })
}

await browser.close()
console.log(JSON.stringify(results, null, 2))

