// 登录页多断点自适应核对：1280/1440/1600/1920/2560 + 移动端
import { chromium } from 'playwright'
import { mkdirSync } from 'node:fs'

const OUT = '.artifacts/web/login'
mkdirSync(OUT, { recursive: true })

const breakpoints = [
  { w: 1280, h: 800, tag: '1280' },
  { w: 1440, h: 900, tag: '1440' },
  { w: 1600, h: 900, tag: '1600' },
  { w: 1920, h: 1080, tag: '1920' },
  { w: 2560, h: 1440, tag: '2560' },
  { w: 1366, h: 768, tag: '1366' },
  { w: 390, h: 844, tag: '390' }
]

const browser = await chromium.launch()
const page = await browser.newPage({ viewport: { width: 1280, height: 800 } })
const rows = []

for (const bp of breakpoints) {
  await page.setViewportSize({ width: bp.w, height: bp.h })
  await page.goto('http://localhost:3000/login', { waitUntil: 'domcontentloaded' })
  await page.waitForSelector('.login-brand', { timeout: 20000 })
  await page.waitForTimeout(700)

  const m = await page.evaluate(() => {
    const rect = (s) => {
      const el = document.querySelector(s)
      if (!el) return null
      const r = el.getBoundingClientRect()
      return { x: +r.x.toFixed(1), y: +r.y.toFixed(1), w: +r.width.toFixed(1), h: +r.height.toFixed(1) }
    }
    const centerX = (s) => {
      const r = rect(s)
      return r ? +(r.x + r.w / 2).toFixed(1) : null
    }
    const visual = document.querySelector('.visual')
    const visualStyle = visual ? getComputedStyle(visual) : null
    const stage = document.querySelector('.visual__stage')
    const stageRect = stage ? stage.getBoundingClientRect() : null
    const layers = [...document.querySelectorAll('.visual__stage .layer')].map((el) => {
      const r = el.getBoundingClientRect()
      const cs = getComputedStyle(el)
      return {
        cls: el.className.replace('layer ', ''),
        w: +r.width.toFixed(1),
        h: +r.height.toFixed(1),
        natural: el.naturalWidth ? el.naturalWidth + 'x' + el.naturalHeight : 'NOT_LOADED',
        opacity: cs.opacity
      }
    })
    return {
      scrollWidth: document.documentElement.scrollWidth,
      innerWidth: window.innerWidth,
      scrollHeight: document.documentElement.scrollHeight,
      innerHeight: window.innerHeight,
      body: rect('.login-body'),
      brand: rect('.login-brand'),
      account: rect('.account'),
      secure: rect('.secure'),
      visual: rect('.visual'),
      visualDisplay: visualStyle ? visualStyle.display : 'MISSING',
      stage: stageRect ? { w: +stageRect.width.toFixed(1), h: +stageRect.height.toFixed(1) } : null,
      legend: rect('.visual__legend'),
      claim: rect('.visual__claim'),
      brandCenter: centerX('.login-brand'),
      accountCenter: centerX('.account'),
      secureCenter: centerX('.secure'),
      layers,
      particles: document.querySelectorAll('.particle').length,
      legendItems: [...document.querySelectorAll('.legend__item')].map((e) => e.textContent.trim()),
      secureText: document.querySelector('.secure')?.textContent.trim(),
      titleFont: getComputedStyle(document.querySelector('.welcome__title')).fontSize,
      visualTitleFont: document.querySelector('.visual__title') ? getComputedStyle(document.querySelector('.visual__title')).fontSize : null,
      bg: visualStyle ? visualStyle.backgroundColor : null
    }
  })

  const overflowX = m.scrollWidth > m.innerWidth
  const overflowY = m.scrollHeight > m.innerHeight + 1
  const brandMisaligned = m.visualDisplay !== 'none' && Math.abs((m.accountCenter ?? 0) - (m.brandCenter ?? 0)) > 1.5
  const secureMisaligned = Math.abs((m.secureCenter ?? 0) - (m.brandCenter ?? 0)) > 1.5
  const brokenLayers = m.visualDisplay === 'none'
    ? []
    : m.layers.filter((l) => l.natural === 'NOT_LOADED' || l.w < 1 || l.h < 1)

  rows.push({ tag: bp.tag, ...m, overflowX, overflowY, brandMisaligned, secureMisaligned, brokenLayers })
  await page.screenshot({ path: `${OUT}/login-${bp.tag}.png`, fullPage: false })
}

for (const r of rows) {
  console.log(
    `${r.tag.padEnd(5)} scroll=${r.scrollWidth}x${r.scrollHeight}/${r.innerWidth}x${r.innerHeight} brand=${r.brand?.w}x${r.brand?.h} ` +
    `account=${r.account?.w}x${r.account?.h} visual=${r.visualDisplay === 'none' ? 'hidden' : r.visual?.w + 'x' + r.visual?.h} ` +
    `stage=${r.stage ? r.stage.w + 'x' + r.stage.h : '-'} legend=${r.legend?.w ?? '-'} ` +
    `title=${r.titleFont} ovX=${r.overflowX} ovY=${r.overflowY} brandMis=${r.brandMisaligned} secureMis=${r.secureMisaligned} broken=${r.brokenLayers.length}`
  )
}

const fails = rows.filter((r) => r.overflowX || r.overflowY || r.brandMisaligned || r.secureMisaligned || r.brokenLayers.length)
console.log(fails.length ? 'RESULT FAIL: ' + fails.map((f) => f.tag).join(',') : 'RESULT PASS')
await browser.close()
