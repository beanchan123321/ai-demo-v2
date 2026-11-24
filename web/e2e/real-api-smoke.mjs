#!/usr/bin/env node
/**
 * 真实后端接口冒烟（不走 mock）：验证码 → 登录 → 逐个调用前端 api/*.js 里声明的读接口。
 * 用法：node web/e2e/real-api-smoke.mjs [gateway]
 * 依赖：本地 docker 容器 ai-v2-redis / ai-v2-mysql 已启动，admin/admin@123 可用。
 * 输出：每条 {name, method, path, http, code, ok}，末尾 PASS/FAIL 汇总与 exit code。
 */
import { execSync } from 'node:child_process'

const GATEWAY = process.argv[2] || 'http://localhost:18081'
const REDIS = process.env.E2E_REDIS_CONTAINER || 'ai-v2-redis'
const REDIS_PASSWORD = process.env.E2E_REDIS_PASSWORD
const USERNAME = process.env.E2E_USERNAME || 'admin'
const PASSWORD = process.env.E2E_PASSWORD || 'Admin@123'

if (!REDIS_PASSWORD) {
  console.error('缺少 E2E_REDIS_PASSWORD（读 ops/.env 的 REDIS_PASSWORD）')
  process.exit(2)
}

function redisGet(key) {
  const out = execSync(
    `docker exec ${REDIS} redis-cli -a ${REDIS_PASSWORD} --no-auth-warning get "${key}"`,
    { encoding: 'utf8' }
  ).trim()
  return out
}

async function call(method, path, { token, data, params, raw } = {}) {
  const url = new URL(GATEWAY + '/api' + path)
  if (params) for (const [k, v] of Object.entries(params)) if (v !== undefined && v !== null && v !== '') url.searchParams.set(k, v)
  const headers = { 'Content-Type': 'application/json' }
  if (token) headers.Authorization = `Bearer ${token}`
  const res = await fetch(url, { method, headers, body: data === undefined ? undefined : JSON.stringify(data) })
  let body
  let text = ''
  try {
    text = await res.text()
    body = raw ? text.slice(0, 120) : JSON.parse(text)
  } catch {
    body = text.slice(0, 120)
  }
  return { http: res.status, body }
}

async function login() {
  const cap = await call('GET', '/admin/user/captcha')
  if (cap.http !== 200) throw new Error('验证码接口失败 ' + cap.http + ' ' + JSON.stringify(cap.body).slice(0, 200))
  const payload = cap.body?.data ?? cap.body
  const key = payload.key || payload.captchaKey
  if (!key) throw new Error('验证码响应缺少 key: ' + JSON.stringify(cap.body).slice(0, 300))
  const code = redisGet(`captcha:login:${key}`)
  if (!code) throw new Error('Redis 未取到验证码 captcha:login:' + key)
  const res = await call('POST', '/admin/user/login', { data: { username: USERNAME, password: PASSWORD, captchaKey: key, captchaCode: code } })
  if (res.http !== 200 || res.body?.code !== 200) throw new Error('登录失败 ' + res.http + ' ' + JSON.stringify(res.body).slice(0, 300))
  const d = res.body.data
  return d.token || d.accessToken || d
}

const READ_CASES = [
  ['首页概览', 'GET', '/overview'],
  ['公开配置', 'GET', '/admin/config/public'],
  ['微应用启用清单', 'GET', '/admin/micro-app/enabled'],
  ['用户分页', 'POST', '/admin/user/page', { pageNum: 1, pageSize: 10 }],
  ['角色分页', 'POST', '/admin/role/page', { pageNum: 1, pageSize: 10 }],
  ['角色下拉', 'GET', '/admin/role/list'],
  ['角色组分页', 'POST', '/admin/role-group/page', { pageNum: 1, pageSize: 10 }],
  ['角色组下拉', 'GET', '/admin/role-group/list'],
  ['菜单树', 'GET', '/admin/menu/tree'],
  ['权限分页', 'POST', '/admin/permission/page', { pageNum: 1, pageSize: 10 }],
  ['权限列表', 'GET', '/admin/permission/list'],
  ['组织树', 'GET', '/admin/dept/tree'],
  ['系统配置', 'GET', '/admin/config'],
  ['微服务分页', 'POST', '/admin/micro-app/page', { pageNum: 1, pageSize: 10 }],
  ['未读消息数', 'GET', '/admin/message/unread-count'],
  ['操作日志', 'GET', '/log/operation/page', undefined, { pageNum: 1, pageSize: 10 }],
  ['异常日志', 'GET', '/log/exception/page', undefined, { pageNum: 1, pageSize: 10 }],
  ['访问审计', 'GET', '/log/access/page', undefined, { pageNum: 1, pageSize: 10 }],
  ['数据源列表', 'GET', '/warehouse/datasource/list'],
  ['数据源类型', 'GET', '/warehouse/datasource/types'],
  ['数据集分组树', 'GET', '/warehouse/dataset/group/tree'],
  ['数据集列表', 'POST', '/warehouse/dataset/list', { pageNum: 1, pageSize: 10 }],
  ['同步任务列表', 'GET', '/warehouse/sync/list', undefined, { pageNum: 1, pageSize: 10 }],
  ['物化表配置', 'GET', '/warehouse/materialized/config/list'],
  ['BI 看板树', 'GET', '/bi/panel/tree'],
  ['BI 我的发布', 'GET', '/bi/panel/my-published'],
  ['BI 首页看板', 'GET', '/bi/panel/home'],
  ['BI 首页范围', 'GET', '/bi/panel/home-scope/list'],
  ['BI 模板列表', 'GET', '/bi/template/list'],
  ['监控规则分页', 'POST', '/monitor/rule/page', { pageNum: 1, pageSize: 10 }],
  ['监控渠道分页', 'POST', '/monitor/channel/page', { pageNum: 1, pageSize: 10 }],
  ['告警事件分页', 'GET', '/monitor/alert-event/page', undefined, { pageNum: 1, pageSize: 10 }],
  ['告警未读', 'GET', '/monitor/alert-event/unread', undefined, { limit: 20 }],
  ['通知历史分页', 'POST', '/monitor/history/page', { pageNum: 1, pageSize: 10 }]
]

const token = await login()
console.log('LOGIN_OK token_len=' + token.length)

const rows = []
for (const [name, method, path, data, params] of READ_CASES) {
  let r
  try {
    r = await call(method, path, { token, data, params })
  } catch (e) {
    rows.push({ name, method, path, http: 0, code: 'ERR', ok: false, note: String(e.message).slice(0, 80) })
    continue
  }
  const code = r.body && typeof r.body === 'object' ? r.body.code : 'RAW'
  const ok = r.http === 200 && (code === 200 || code === 'RAW')
  rows.push({ name, method, path, http: r.http, code, ok, note: ok ? '' : JSON.stringify(r.body).slice(0, 160) })
}

const pad = (s, n) => String(s).padEnd(n)
console.log(pad('结果', 6) + pad('HTTP', 6) + pad('业务码', 8) + pad('方法', 6) + pad('接口', 42) + '说明')
for (const r of rows) {
  console.log((r.ok ? 'PASS' : 'FAIL') + '  ' + pad(r.http, 6) + pad(r.code, 8) + pad(r.method, 6) + pad(r.path, 42) + r.note)
}

const failed = rows.filter((r) => !r.ok)
console.log(`\nTOTAL ${rows.length}  PASS ${rows.length - failed.length}  FAIL ${failed.length}`)
if (failed.length) {
  console.log('\n失败清单：')
  for (const f of failed) console.log(`- ${f.name} ${f.method} ${f.path} → HTTP ${f.http} / ${f.code} ${f.note}`)
}
process.exit(failed.length ? 1 : 0)
