// 登录按钮：防重复点击 + 加载动效 + 校验提示平滑展开（不预留空位）
import { chromium } from 'playwright'
import { mkdirSync } from 'node:fs'

const OUT = '.artifacts/web/login'
mkdirSync(OUT, { recursive: true })

const browser = await chromium.launch()
const page = await browser.newPage({ viewport: { width: 1440, height: 900 } })
let failed = 0
const check = (ok, label, extra = '') => {
  if (!ok) failed += 1
  console.log(`${ok ? 'OK  ' : 'FAIL'} ${label}${extra ? ` ${extra}` : ''}`)
}
const measure = () => page.evaluate(() => {
  const items = [...document.querySelectorAll('.login-form .el-form-item')]
  const submit = document.querySelector('.login-submit').getBoundingClientRect()
  const errors = [...document.querySelectorAll('.login-form .el-form-item__error')]
  return {
    heights: items.map((i) => +i.getBoundingClientRect().height.toFixed(1)),
    submitTop: Math.round(submit.top),
    errCount: errors.length,
    errHeights: errors.map((e) => +e.getBoundingClientRect().height.toFixed(1)),
    overlap: items.some((item, i) => {
      const err = item.querySelector('.el-form-item__error')
      const next = items[i + 1]
      if (!err || !next) return false
      return err.getBoundingClientRect().bottom - next.getBoundingClientRect().top > 0.5
    }),
    shift: document.documentElement.scrollHeight > window.innerHeight + 1
  }
})

await page.goto('http://localhost:3010/login', { waitUntil: 'domcontentloaded' })
await page.waitForSelector('.login-submit', { timeout: 20000 })
await page.waitForTimeout(600)
const before = await measure()
check(before.errCount === 0, '初始无错误提示、无预留空位', `heights=${before.heights}`)

await page.locator('.el-input__inner').nth(0).fill('')
await page.locator('input[type=password]').fill('')
await page.locator('.el-input__inner').nth(2).fill('')
await page.locator('.login-submit').click()

await page.waitForTimeout(90)
const mid = await measure()
await page.waitForTimeout(500)
const done = await measure()

const grewSmoothly = mid.heights[0] > before.heights[0] && mid.heights[0] < done.heights[0]
check(grewSmoothly, '错误提示按高度过渡平滑展开（存在中间帧）', `before=${before.heights[0]} mid=${mid.heights[0]} done=${done.heights[0]}`)
check(done.errCount === 3, '三条错误提示均显示', `count=${done.errCount}`)
check(done.errHeights.every((h) => h >= 12), '错误文案有完整显示高度', JSON.stringify(done.errHeights))
check(!done.overlap, '错误文案不与下一行重叠')
check(!done.shift, '1440x900 无纵向溢出')
await page.screenshot({ path: `${OUT}/login-guard-errors.png` })

let loginCalls = 0
await page.route('**/login', async (route) => {
  // 页面自身的 /login 文档请求不拦截，只拦登录接口
  if (route.request().resourceType() === 'document') return route.continue()
  loginCalls += 1
  await new Promise((r) => setTimeout(r, 900))
  await route.fulfill({
    status: 200,
    contentType: 'application/json',
    body: JSON.stringify({ code: 0, message: 'ok', data: { token: 'e2e-token', refreshToken: 'e2e-refresh', user: { id: 1, username: 'admin', nickname: '管理员' } } })
  })
})

await page.goto('http://localhost:3010/login', { waitUntil: 'domcontentloaded' })
await page.waitForSelector('.login-submit', { timeout: 20000 })
await page.waitForTimeout(600)
await page.locator('.el-input__inner').nth(0).fill('admin')
await page.locator('input[type=password]').fill('Admin@123')
await page.locator('.el-input__inner').nth(2).fill('1234')

await page.evaluate(() => {
  const btn = document.querySelector('.login-submit')
  for (let i = 0; i < 5; i += 1) btn.click()
})
await page.waitForTimeout(200)

const busy = await page.evaluate(() => {
  const btn = document.querySelector('.login-submit')
  const spinner = btn.querySelector('.login-submit__spinner')
  return {
    hasSpinner: Boolean(spinner),
    text: btn.textContent.trim(),
    spinning: spinner ? getComputedStyle(spinner).animationName : null,
    busyClass: btn.classList.contains('is-submitting'),
    ariaBusy: btn.getAttribute('aria-busy')
  }
})
check(busy.hasSpinner, '点击后出现旋转指示器')
check(Boolean(busy.spinning) && busy.spinning.startsWith('submit-spin'), '指示器旋转动画生效', `animation=${busy.spinning}`)
check(busy.text.includes('登录中'), '按钮文案切换为登录中', `text=${busy.text}`)
check(busy.busyClass && busy.ariaBusy === 'true', '按钮进入提交中状态（不可重复点击）')
await page.screenshot({ path: `${OUT}/login-guard-loading.png` })

await page.waitForTimeout(1600)
check(loginCalls === 1, '连点 5 次只发出 1 次登录请求', `calls=${loginCalls}`)

console.log(failed ? `RESULT FAIL (${failed})` : 'RESULT PASS')
await browser.close()
