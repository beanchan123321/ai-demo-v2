// 真实后端浏览器 E2E：真实图形验证码登录 + 全路由巡检
//
// 用法：
//   node web/e2e/real-ui-e2e.mjs                 全量巡检
//   node web/e2e/real-ui-e2e.mjs --route=/home   只跑单条（调试用）
//
// 前置：
//   1) shell(3000) 与 5 个微应用 dev server(3002~3006) 全部启动；
//   2) shell 以真实后端模式运行：
//        $env:VITE_USE_MOCK='false'; $env:VITE_PROXY_TARGET='http://localhost:18081'; npm run dev
//   3) 网关 18081 可登录；Redis 容器可达（脚本从 Redis 读图形验证码答案）。
//
// 说明：脚本不负责启动/重启任何 dev server，也不修改任何业务数据。
import { chromium } from 'playwright'
import { execFileSync } from 'node:child_process'
import { readFileSync, mkdirSync, existsSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const HERE = dirname(fileURLToPath(import.meta.url))
const REPO = resolve(HERE, '../..')
const ART_DIR = resolve(REPO, '.artifacts/web/e2e-real')

const BASE = process.env.E2E_BASE_URL || 'http://localhost:3000'
const USERNAME = process.env.E2E_USERNAME || 'admin'
const PASSWORD = process.env.E2E_PASSWORD || 'Admin@123'
const REDIS_CONTAINER = process.env.E2E_REDIS_CONTAINER || 'ai-v2-redis'
const ROUTE_TIMEOUT = Number(process.env.E2E_ROUTE_TIMEOUT || 30000)
const TOTAL_BUDGET_MS = Number(process.env.E2E_TOTAL_BUDGET_MS || 8 * 60 * 1000)

// ── 环境参数 ────────────────────────────────────────────────
function readDotEnv() {
  const p = resolve(REPO, 'ops/.env')
  if (!existsSync(p)) return {}
  const out = {}
  for (const line of readFileSync(p, 'utf8').split(/\r?\n/)) {
    const m = line.match(/^([A-Z0-9_]+)=(.*)$/)
    if (m) out[m[1]] = m[2].trim().replace(/^["']|["']$/g, '')
  }
  return out
}

const dotEnv = readDotEnv()
const REDIS_PASSWORD = process.env.E2E_REDIS_PASSWORD || dotEnv.REDIS_PASSWORD || ''

function redisGet(key) {
  const args = ['exec', REDIS_CONTAINER, 'redis-cli', '-a', REDIS_PASSWORD, '--no-auth-warning', 'get', key]
  try {
    return execFileSync('docker', args, { encoding: 'utf8', timeout: 15000 }).trim()
  } catch (error) {
    return `__ERR__${String(error?.message || error).slice(0, 160)}`
  }
}

// ── 路由清单 ────────────────────────────────────────────────
// rows:  'require' 必须渲染出数据行 | 'any' 允许空态 | 'none' 非表格页
// 说明：'any' 的路由对应真实库中确实为空表，已在注释里写明依据。
const ROUTES = [
  { path: '/home', root: '.home', rows: 'any', dash: true, note: '首页 KPI / 驾驶舱 / 个人信息' },
  { path: '/system/user', root: '.user-page', rows: 'require' },
  { path: '/system/role', root: '.page-shell', rows: 'require' },
  { path: '/system/role-group', root: '.page-shell', rows: 'any', note: '真实库 sys_role_group 仅 1 条，可能被默认筛选' },
  { path: '/system/menu', root: '.page-shell', rows: 'require' },
  { path: '/system/permission', root: '.page-shell', rows: 'require' },
  { path: '/system/dept', root: '.dept-page', rows: 'none', tree: true, note: '组织树 + 单位详情布局，无初始表格行' },
  { path: '/system/config', root: '.config-page', rows: 'none', form: true, note: '表单页' },
  { path: '/system/message', root: '.page-shell', rows: 'require' },
  { path: '/system/micro-app', root: '.micro-page', rows: 'require', note: '微服务管理（本轮新增菜单）' },
  { path: '/log/operation', root: '.log-page', rows: 'require' },
  { path: '/log/exception', root: '.log-page', rows: 'require' },
  { path: '/log/access', root: '.log-page', rows: 'require' },
  { path: '/warehouse/datasource', root: '.dw-page', rows: 'require' },
  { path: '/warehouse/dataset', root: '.dw-page', rows: 'require' },
  { path: '/warehouse/sync', root: '.dw-page', rows: 'require' },
  { path: '/warehouse/materialized', root: '.dw-page', rows: 'any', note: '真实库 dw_materialized_table 为空' },
  { path: '/warehouse/seatunnel', root: '.dw-page', rows: 'require' },
  { path: '/bi/dashboard', root: '.bi-page', rows: 'any', note: '大屏列表，真实库 bi_panel_group 3 条（含已删除标记，按接口口径渲染）' },
  { path: '/bi/template', root: '.bi-page', rows: 'require', note: '模板市场卡片列表（.t-card），真实库 bi_panel_template 2 条' },
  { path: '/monitor/rule', root: '.monitor-page', rows: 'require' },
  { path: '/monitor/channel', root: '.monitor-page', rows: 'require', note: '默认「发送渠道」页签，真实库 4 条中发送类 2 条' },
  { path: '/monitor/alert', root: '.monitor-page', rows: 'require', note: '真实库 monitor_alert_event 4 条' },
  { path: '/monitor/history', root: '.monitor-page', rows: 'require', note: '真实库 monitor_notification_history 4 条' },
  { path: '/monitor/log', root: '.monitor-page', rows: 'any', note: '需 ruleId 上下文，无上下文不发请求属预期' }
]

const onlyRoute = (process.argv.find((a) => a.startsWith('--route=')) || '').replace('--route=', '')
const targets = onlyRoute ? ROUTES.filter((r) => r.path === onlyRoute) : ROUTES

// ── 忽略规则 ────────────────────────────────────────────────
// 微应用 remoteEntry / 分包资源：单独统计为「微应用注册」问题，不计入单页 4xx
const MICRO_ASSET = /\/micro\/([a-z0-9-]+)\/(?:remoteEntry\.js|assets\/)/i
const IGNORE_URL = [/favicon\.ico/i, /\.map(\?|$)/i, /\/@vite\//i, /\/__vite_ping/i, /hot-update/i]
const IGNORE_CONSOLE = [
  /ResizeObserver loop/i,
  /Failed to load resource/i, // 由 HTTP 4xx/5xx 断言单独覆盖，避免同一问题重复计数
  /Download the Vue Devtools/i
]
const isIgnoredUrl = (url) => IGNORE_URL.some((re) => re.test(url))
const isIgnoredConsole = (text) => IGNORE_CONSOLE.some((re) => re.test(text))

// ── 主流程 ──────────────────────────────────────────────────
mkdirSync(ART_DIR, { recursive: true })

const declaredMode = process.env.VITE_USE_MOCK === 'false' ? '真实后端(VITE_USE_MOCK=false)' : '未声明（VITE_USE_MOCK 不是 false，可能仍是 mock）'
console.log(`[e2e] base=${BASE} mode=${declaredMode} routes=${targets.length} user=${USERNAME}`)
if (!REDIS_PASSWORD) console.log('[e2e] 警告：未取到 REDIS_PASSWORD，验证码大概率取不到')

const browser = await chromium.launch()
const context = await browser.newContext({ viewport: { width: 1920, height: 1080 } })
const page = await context.newPage()
page.setDefaultTimeout(ROUTE_TIMEOUT)

let httpErrors = []
let consoleErrors = []
let pageErrors = []
const microFailures = new Map()

page.on('response', (res) => {
  const status = res.status()
  const url = res.url()
  if (status < 400 || isIgnoredUrl(url)) return
  const micro = url.match(MICRO_ASSET)
  if (micro) {
    if (!microFailures.has(micro[1])) microFailures.set(micro[1], `${status} ${url.replace(BASE, '')}`)
    return
  }
  httpErrors.push({ status, url })
})
page.on('console', (msg) => {
  if (msg.type() !== 'error') return
  const text = msg.text()
  const micro = text.match(/\[micro\]\s*([\w-]+)\s*路由加载失败/)
  if (micro) {
    if (!microFailures.has(micro[1])) microFailures.set(micro[1], 'remoteEntry 加载失败')
    return
  }
  if (isIgnoredConsole(text)) return
  consoleErrors.push(text.slice(0, 300))
})
page.on('pageerror', (err) => pageErrors.push(String(err?.message || err).slice(0, 300)))

function resetCollectors() {
  httpErrors = []
  consoleErrors = []
  pageErrors = []
}

const slugOf = (route) => route.replace(/^\//, '').replace(/\//g, '-') || 'root'

async function login() {
  try {
    await page.goto(`${BASE}/login`, { waitUntil: 'domcontentloaded', timeout: 20000 })
  } catch (error) {
    throw new Error(`无法打开 ${BASE}/login，shell dev server 可能未启动：${String(error?.message || error).slice(0, 160)}`, { cause: error })
  }
  await page.waitForSelector('.login-brand', { timeout: 20000 })
  // 等首屏验证码请求结束，避免「点击刷新」被 loading 守卫吞掉
  await page.waitForTimeout(1200)

  let code = ''
  let key = ''
  for (let attempt = 1; attempt <= 3 && !code; attempt += 1) {
    const waiter = page.waitForResponse((r) => r.url().includes('/admin/user/captcha'), { timeout: 15000 })
    await page.locator('.captcha-box').click()
    const res = await waiter
    let body
    try {
      body = await res.json()
    } catch {
      body = null
    }
    key = body?.data?.key || ''
    if (!key) {
      console.log(`[e2e] 第 ${attempt} 次取验证码 key 失败，响应体：${JSON.stringify(body).slice(0, 200)}`)
      continue
    }
    if (key.startsWith('mock')) {
      throw new Error(`验证码 key=${key} 来自 mock 插件：shell 仍运行在 mock 模式，请用 VITE_USE_MOCK=false 重启 3000`)
    }
    code = redisGet(`captcha:login:${key}`)
    if (!code || code.startsWith('__ERR__')) {
      console.log(`[e2e] 第 ${attempt} 次 Redis 取码失败 key=${key} -> ${String(code).slice(0, 120)}`)
      code = ''
    }
  }
  if (!code) throw new Error('无法从 Redis 取到图形验证码答案（检查容器名 / REDIS_PASSWORD / captcha:login: 前缀）')
  console.log(`[e2e] 验证码已取到 key=${key} code=${code}`)

  await page.locator('.el-input__inner').nth(0).fill(USERNAME)
  await page.locator('input[type=password]').fill(PASSWORD)
  await page.locator('.el-input__inner').nth(2).fill(code)
  await page.locator('.login-form .login-submit').first().click()

  try {
    await page.waitForURL(/\/home/, { timeout: 20000 })
  } catch {
    const tips = await page
      .evaluate(() => [...document.querySelectorAll('.el-message, .el-form-item__error')].map((e) => e.textContent.trim()))
      .catch(() => [])
    throw new Error(`登录未跳转 /home；页面提示：${JSON.stringify(tips)}`)
  }
  const token = await page.evaluate(() => localStorage.getItem('ai-demo-token') || localStorage.getItem('token') || '')
  console.log(`[e2e] 登录成功 url=${page.url()} tokenLen=${String(token).length}`)
}

const results = []

/** 路由未命中（微应用未注册时 shell 会重定向回 /home），单独区分于真实加载异常 */
class RouteMiss extends Error {}

async function inspect(route) {
  resetCollectors()
  const started = Date.now()
  const reasons = []
  let rows = 0

  try {
    await page.goto(`${BASE}${route.path}`, { waitUntil: 'domcontentloaded', timeout: ROUTE_TIMEOUT })
    // 根节点渲染 与 路径被重定向 二选一竞速：微应用 remoteEntry 加载失败时，
    // 未注册的路径会被 shell 的 NotFound 兜底重定向回 /home，此时应快速失败而不是干等 15s
    const outcome = await Promise.race([
      page
        .waitForSelector(route.root, { timeout: 15000 })
        .then(() => 'rendered')
        .catch(() => 'timeout'),
      page
        .waitForFunction((p) => location.pathname !== p, route.path, { timeout: 15000 })
        .then(() => 'redirected')
        .catch(() => 'timeout')
    ])
    if (outcome === 'redirected') {
      const actual = await page.evaluate(() => location.pathname)
      reasons.push(`路由未命中，实际落在 ${actual}（微应用未注册或 remoteEntry 加载失败）`)
      throw new RouteMiss('route miss')
    }
    if (outcome === 'timeout') {
      throw new Error(`等待 ${route.root} 渲染超时 15s`)
    }
    await page.waitForTimeout(900) // 等首屏数据请求与渲染稳定

    const snapshot = await page.evaluate(() => {
      const count = (sel) => document.querySelectorAll(sel).length
      let r = count('.el-table__row')
      if (!r) r = count('.bi-card.panel-card')
      if (!r) r = count('.t-card')
      return {
        pathname: location.pathname,
        rows: r,
        emptyVisible: count('.el-table__empty-block, .grid-empty') > 0,
        treeNodes: count('.el-tree-node'),
        dashGrid: count('.dash-grid'),
        forms: count('.el-form'),
        errorMessages: [...document.querySelectorAll('.el-message--error')].map((e) => e.textContent.trim())
      }
    })

    rows = snapshot.rows

    if (snapshot.pathname !== route.path) {
      reasons.push(`路由未命中，实际落在 ${snapshot.pathname}（微应用未注册或 remoteEntry 加载失败）`)
    }
    if (snapshot.errorMessages.length) reasons.push(`页面错误提示：${snapshot.errorMessages.join(' | ')}`)
    if (route.rows === 'require' && rows === 0) {
      reasons.push(snapshot.emptyVisible ? '表格为空态，但该表在真实库中有数据' : '表格未渲染出数据行，也没有空态')
    }
    if (route.form && snapshot.forms === 0) reasons.push('表单页未渲染出 .el-form')
    if (route.tree && snapshot.treeNodes === 0) reasons.push('组织树未渲染出 .el-tree-node')
    if (route.dash && snapshot.dashGrid === 0) reasons.push('首页未渲染出驾驶舱区域 .dash-grid')
  } catch (error) {
    if (!(error instanceof RouteMiss)) reasons.push(`加载异常：${String(error?.message || error).slice(0, 200)}`)
  }

  if (httpErrors.length) {
    reasons.push(`HTTP 异常 ${httpErrors.map((e) => `${e.status} ${e.url.replace(BASE, '')}`).join(' ; ')}`)
  }
  if (consoleErrors.length) reasons.push(`console.error：${consoleErrors.join(' | ')}`)
  if (pageErrors.length) reasons.push(`页面异常：${pageErrors.join(' | ')}`)

  const ok = reasons.length === 0
  results.push({
    route: route.path,
    ok,
    rows,
    http4xx: httpErrors.length,
    consoleErr: consoleErrors.length + pageErrors.length,
    ms: Date.now() - started,
    reasons
  })

  const tag = ok ? 'PASS' : 'FAIL'
  console.log(
    `${tag}  ${route.path.padEnd(26)} rows=${String(rows).padEnd(4)} http4xx=${String(httpErrors.length).padEnd(3)} consoleErr=${String(
      consoleErrors.length + pageErrors.length
    ).padEnd(3)} ${Date.now() - started}ms`
  )
  if (!ok) {
    for (const reason of reasons) console.log(`      ↳ ${reason}`)
    try {
      await page.screenshot({ path: resolve(ART_DIR, `${slugOf(route.path)}.png`), fullPage: true })
    } catch {
      /* 截图失败不影响结论 */
    }
  }
}

let fatal = null
const deadline = Date.now() + TOTAL_BUDGET_MS

try {
  await login()
  for (const route of targets) {
    if (Date.now() > deadline) {
      fatal = `总预算 ${Math.round(TOTAL_BUDGET_MS / 1000)}s 已用尽，剩余路由未执行`
      break
    }
    await inspect(route)
  }
} catch (error) {
  fatal = String(error?.message || error)
}

await browser.close()

const passed = results.filter((r) => r.ok).length
const failed = results.filter((r) => !r.ok)
const microList = [...microFailures.entries()].map(([name, reason]) => `${name} (${reason})`)

console.log('')
console.log(`TOTAL ${results.length}  PASS ${passed}  FAIL ${failed.length}${fatal ? '  ABORTED' : ''}`)
if (microList.length) {
  console.log(`微应用注册异常 ${microList.length} 个：${microList.join(' | ')}`)
  console.log('  ↳ 对应微应用的 dev server 未启动或端口不通，其下所有路由会落到 /home')
}
if (fatal) console.log(`中止原因：${fatal}`)
if (failed.length) {
  console.log('失败清单：')
  for (const item of failed) console.log(`- ${item.route} → ${item.reasons.join(' / ')}`)
}
if (failed.length || fatal || microList.length) process.exit(1)
process.exit(0)
