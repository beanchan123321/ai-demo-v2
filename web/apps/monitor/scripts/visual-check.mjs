// @AI-GEN:2026-11-24 [NEW] by [Codex] vue_developer - 监控微应用五页真实渲染自检：1920/390 截图 + 390 无横向溢出（ADV-118）
import { mkdirSync } from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { chromium } from 'playwright'

const appDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const webDir = path.resolve(appDir, '../..')
const outDir = path.resolve(webDir, '.artifacts/agent-system/monitor/figma-selfcheck')
const baseUrl = 'http://localhost:3006/micro/monitor'
const mockApiUrl = 'http://localhost:3006/api/monitor/rule/page'

const routes = [
  { key: 'rule', label: '监控规则', path: '/monitor/rule' },
  { key: 'channel', label: '通知渠道', path: '/monitor/channel' },
  { key: 'alert', label: '告警事件', path: '/monitor/alert' },
  { key: 'history', label: '通知历史', path: '/monitor/history' },
  {
    key: 'log',
    label: '执行记录',
    path: `/monitor/log?ruleId=501&ruleName=${encodeURIComponent('核心库连接数超限')}`
  }
]

async function assertMockApi() {
  try {
    const res = await fetch(mockApiUrl, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ pageNum: 1, pageSize: 1 })
    })
    const payload = await res.json()
    if (payload?.code !== 200) throw new Error(`mock 返回 code=${payload?.code}`)
  } catch (error) {
    throw new Error(
      `监控页面 API 不可用（${mockApiUrl}）。请先启动 shell 3000（带 mock）与 monitor 3006。原始错误：${error.message}`,
      { cause: error }
    )
  }
}

async function main() {
  mkdirSync(outDir, { recursive: true })
  await assertMockApi()

  const browser = await chromium.launch({ args: ['--hide-scrollbars'] })
  const context = await browser.newContext()
  await context.addInitScript(() => {
    localStorage.setItem('ai-demo-perm-codes', JSON.stringify(['*']))
    localStorage.setItem('ai-demo-token', 'visual-check-token')
    localStorage.setItem('ai-demo-user', JSON.stringify({ id: 1, username: 'admin', realName: 'Bean' }))
  })

  const page = await context.newPage()
  const consoleErrors = []
  page.on('pageerror', (error) => consoleErrors.push(`pageerror: ${error.message}`))
  page.on('console', (message) => {
    if (message.type() === 'error') consoleErrors.push(`console: ${message.text()}`)
  })

  const results = []
  for (const viewport of [
    { name: '1920', width: 1920, height: 1080 },
    { name: '390', width: 390, height: 844 }
  ]) {
    await page.setViewportSize({ width: viewport.width, height: viewport.height })
    for (const route of routes) {
      await page.goto(`${baseUrl}${route.path}`, { waitUntil: 'domcontentloaded' })
      await page.waitForSelector('.monitor-page', { timeout: 20000 })
      await page.waitForTimeout(1400)
      const metrics = await page.evaluate(() => ({
        path: location.pathname + location.search,
        scrollWidth: document.documentElement.scrollWidth,
        innerWidth: window.innerWidth,
        pageVisible: Boolean(document.querySelector('.monitor-page')),
        rows: document.querySelectorAll('.el-table__row').length,
        emptyVisible: Boolean(document.querySelector('.monitor-empty'))
      }))
      const file = path.join(outDir, `${route.key}-${viewport.name}.png`)
      await page.screenshot({ path: file, fullPage: true })
      results.push({ viewport: viewport.name, key: route.key, label: route.label, file, ...metrics })
    }
  }

  await browser.close()

  const overflow = results.filter(
    (item) => item.viewport === '390' && (item.scrollWidth !== 390 || item.innerWidth !== 390)
  )
  const missing = results.filter((item) => !item.pageVisible)

  console.log('MONITOR_VISUAL ' + JSON.stringify({ outDir, results, consoleErrors, overflow, missing }, null, 2))
  if (overflow.length || missing.length || consoleErrors.length) {
    process.exitCode = 1
  }
}

main().catch((error) => {
  console.error('MONITOR_VISUAL_FAILED ' + error.message)
  process.exitCode = 1
})
