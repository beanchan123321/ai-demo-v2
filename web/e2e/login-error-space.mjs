// 登录页错误提示占位核对：红色文案必须有完整空间，不与下一行重叠
import { chromium } from 'playwright'
import { mkdirSync } from 'node:fs'

const OUT = '.artifacts/web/login'
mkdirSync(OUT, { recursive: true })

const browser = await chromium.launch()
const page = await browser.newPage({ viewport: { width: 1920, height: 1080 } })
let failed = 0

for (const [w, h] of [[1280, 800], [1440, 900], [1600, 900], [1920, 1080], [2560, 1440], [390, 844]]) {
  await page.setViewportSize({ width: w, height: h })
  await page.goto('http://localhost:3010/login', { waitUntil: 'domcontentloaded' })
  await page.waitForSelector('.login-submit', { timeout: 20000 })
  await page.waitForTimeout(400)

  await page.locator('.el-input__inner').nth(0).fill('')
  await page.locator('input[type=password]').fill('')
  await page.locator('.el-input__inner').nth(2).fill('')
  await page.locator('.login-submit').click()
  // el-form-item__error 用 el-zoom-in-top 入场过渡，过渡未结束会测到 scaleY≈0 的瞬时高度
  await page.waitForFunction(() => {
    const errs = [...document.querySelectorAll('.login-form .el-form-item__error')]
    return errs.length === 3 && errs.every((e) => e.getBoundingClientRect().height > 10)
  }, null, { timeout: 5000 })
  await page.waitForTimeout(150)

  const res = await page.evaluate(() => {
    const items = [...document.querySelectorAll('.login-form .el-form-item')]
    const errors = [...document.querySelectorAll('.login-form .el-form-item__error')]
    const detail = items.map((item, i) => {
      const ir = item.getBoundingClientRect()
      const err = item.querySelector('.el-form-item__error')
      const next = items[i + 1]
      const er = err ? err.getBoundingClientRect() : null
      return {
        text: err?.textContent.trim() || '',
        itemBottom: Math.round(ir.bottom),
        errTop: er ? Math.round(er.top) : null,
        errBottom: er ? Math.round(er.bottom) : null,
        errH: er ? Math.round(er.height) : null,
        nextTop: next ? Math.round(next.getBoundingClientRect().top) : null,
        overflowPastItem: er ? Math.round(er.bottom - ir.bottom) : 0,
        overlapNext: er && next ? Math.round(er.bottom - next.getBoundingClientRect().top) : 0
      }
    })
    const form = document.querySelector('.login-form')
    return {
      count: errors.length,
      detail,
      formClipped: form ? form.scrollHeight > form.clientHeight + 1 : false,
      docOverflowY: document.documentElement.scrollHeight > window.innerHeight + 1
    }
  })

  const bad = res.detail.filter((d) => d.overlapNext > 0 || (d.errH !== null && d.errH < 10))
  if (res.count !== 3 || bad.length) failed += 1
  console.log(`${w}x${h} errors=${res.count} overlap=${bad.length} formClipped=${res.formClipped} docOvY=${res.docOverflowY}`)
  for (const d of res.detail) {
    console.log(`   "${d.text}" errH=${d.errH} pastItem=${d.overflowPastItem} overlapNext=${d.overlapNext}`)
  }
  await page.screenshot({ path: `${OUT}/login-error-${w}.png`, fullPage: false })
}

console.log(failed ? `RESULT FAIL (${failed})` : 'RESULT PASS')
await browser.close()
