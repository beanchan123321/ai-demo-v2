// 登录页 Figma 42:2 几何/样式核对 + V1 交互（空验证、验证码必填、登录跳转）
import { chromium } from 'playwright'

const browser = await chromium.launch()
const page = await browser.newPage({ viewport: { width: 1920, height: 1080 } })
await page.goto('http://localhost:3000/login', { waitUntil: 'domcontentloaded' })
await page.waitForSelector('.login-brand', { timeout: 20000 })
await page.waitForTimeout(600)

const box = async (sel) => page.evaluate((s) => {
  const el = document.querySelector(s)
  if (!el) return null
  const r = el.getBoundingClientRect()
  const c = getComputedStyle(el)
  return {
    x: Math.round(r.x), y: Math.round(r.y), w: Math.round(r.width), h: Math.round(r.height),
    bg: c.backgroundColor, color: c.color, radius: c.borderRadius,
    font: c.fontSize + '/' + c.fontWeight, border: c.borderColor
  }
}, sel)

const metrics = {
  body: await box('.login-body'),
  brand: await box('.login-brand'),
  account: await box('.account'),
  title: await box('.welcome__title'),
  eyebrow: await box('.welcome__eyebrow'),
  label: await box('.el-form-item__label'),
  input: await box('.el-input__wrapper'),
  captcha: await box('.captcha-box'),
  submit: await box('.login-submit'),
  secure: await box('.secure'),
  visual: await box('.visual'),
  claimTitle: await box('.visual__title'),
  stage: await box('.visual__stage'),
  core: await box('.layer--core'),
  gridOpacity: await page.evaluate(() => getComputedStyle(document.querySelector('.visual__grid')).opacity),
  coreAnimation: await page.evaluate(() => getComputedStyle(document.querySelector('.layer--core')).animationName),
  legend: await page.evaluate(() => [...document.querySelectorAll('.legend__item')].map((e) => e.textContent.trim())),
  secureText: await page.evaluate(() => document.querySelector('.secure')?.textContent.trim()),
  captchaHasImage: await page.evaluate(() => !!document.querySelector('.captcha-box img'))
}
console.log('METRICS ' + JSON.stringify(metrics))
await page.screenshot({ path: '.artifacts/web/figma-audit/login-1920.png', fullPage: true })

// 交互回归走 mock（真实环境验证码不可预知），几何核对走真实环境
await page.goto('http://localhost:3010/login', { waitUntil: 'domcontentloaded' })
await page.waitForSelector('.login-brand', { timeout: 20000 })
await page.waitForTimeout(500)

// 空值校验：三个字段都应行内报错
await page.locator('.el-input__inner').nth(0).fill('')
await page.locator('input[type=password]').fill('')
await page.locator('.el-input__inner').nth(2).fill('')
await page.locator('.login-submit').click()
await page.waitForTimeout(600)
const errors = await page.evaluate(() => [...document.querySelectorAll('.el-form-item__error')].map((e) => e.textContent.trim()))
console.log('EMPTY_ERRORS ' + JSON.stringify(errors))
await page.screenshot({ path: '.artifacts/web/figma-audit/login-1920-empty.png', fullPage: true })

// 正常登录（mock 验证码接受任意 4 位）
await page.locator('.el-input__inner').nth(0).fill('admin')
await page.locator('input[type=password]').fill('admin123')
await page.locator('.el-input__inner').nth(2).fill('ABCD')
await page.locator('.login-submit').click()
await page.waitForURL(/\/home/, { timeout: 20000 })
console.log('LOGIN_OK ' + page.url())

await page.evaluate(() => localStorage.clear())
await page.setViewportSize({ width: 390, height: 844 })
await page.goto('http://localhost:3000/login', { waitUntil: 'domcontentloaded' })
await page.waitForSelector('.login-brand', { timeout: 20000 })
await page.waitForTimeout(500)
const narrow = await page.evaluate(() => ({
  docScrollWidth: document.documentElement.scrollWidth,
  innerWidth: window.innerWidth,
  visualHidden: getComputedStyle(document.querySelector('.visual')).display === 'none',
  brandW: Math.round(document.querySelector('.login-brand').getBoundingClientRect().width)
}))
console.log('NARROW ' + JSON.stringify(narrow))
await page.screenshot({ path: '.artifacts/web/figma-audit/login-390.png', fullPage: true })
await browser.close()
