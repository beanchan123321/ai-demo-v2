import {
  accessLogs,
  alertEvents,
  configs,
  datasets,
  datasources,
  defaultMicroApps,
  departments,
  exceptionLogs,
  materializedTables,
  menus,
  messages,
  monitorChannels,
  monitorLogs,
  monitorRules,
  notifyHistory,
  operationLogs,
  overview,
  panels,
  permissions,
  roleGroups,
  roles,
  seatunnelJobs,
  syncTasks,
  templates,
  users
} from './fixtures.js'

const ok = (data, message = 'success') => ({ code: 200, message, data })
const fail = (code, message) => ({ code, message, data: null })

function paginate(list, params = {}) {
  const pageNum = Number(params.pageNum || params.page || 1)
  const pageSize = Number(params.pageSize || params.size || 10)
  const start = (pageNum - 1) * pageSize
  const records = list.slice(start, start + pageSize)
  return { records, total: list.length, pageNum, pageSize, totalPages: Math.ceil(list.length / pageSize) }
}

function match(value, keyword) {
  if (!keyword) return true
  return String(value ?? '').toLowerCase().includes(String(keyword).toLowerCase())
}

function readBody(req) {
  return new Promise((resolve) => {
    let raw = ''
    req.on('data', (chunk) => {
      raw += chunk
    })
    req.on('end', () => {
      try {
        resolve(raw ? JSON.parse(raw) : {})
      } catch {
        resolve({})
      }
    })
  })
}

/** 开发态 mock 注册中心（内存态；重启后回到内置清单） */
let microApps = defaultMicroApps.map((m) => ({ ...m }))

function microAppHandlers(path, method, body) {
  if (path === '/admin/micro-app/enabled') {
    return ok(microApps.filter((m) => m.status === 1).sort((a, b) => a.sortOrder - b.sortOrder))
  }
  if (path === '/admin/micro-app/page' || path === '/admin/micro-app/list') {
    const filtered = microApps
      .filter((m) => match(`${m.appCode} ${m.appName}`, body.keyword))
      .sort((a, b) => a.sortOrder - b.sortOrder)
    return ok(path.endsWith('list') ? filtered : paginate(filtered, body))
  }
  if (path === '/admin/micro-app/save') {
    const item = { ...body, id: String(Date.now()), status: body.status ?? 1, updateTime: new Date().toISOString() }
    microApps.push(item)
    return ok(item, '注册成功')
  }
  if (path === '/admin/micro-app/update') {
    microApps = microApps.map((m) =>
      m.id === String(body.id) ? { ...m, ...body, updateTime: new Date().toISOString() } : m
    )
    return ok(null, '更新成功')
  }
  if (path === '/admin/micro-app/delete') {
    microApps = microApps.filter((m) => m.id !== String(body.id))
    return ok(null, '删除成功')
  }
  if (path === '/admin/micro-app/status') {
    microApps = microApps.map((m) =>
      m.id === String(body.id) ? { ...m, status: body.status, updateTime: new Date().toISOString() } : m
    )
    return ok(null, '状态已更新')
  }
  return null
}

async function handle(path, method, body) {
  // 认证与基础信息
  if (path === '/admin/user/login') {
    if (!body.username || !body.password) return fail(400, '请输入用户名和密码')
    return ok({
      token: 'mock-jwt-token',
      refreshToken: 'mock-refresh-token',
      mustChangePwd: false,
      needTotp: false,
      user: { id: '10001', username: body.username, realName: 'Bean', phone: '138****0001', email: 'bean@aidemo.cn', avatar: '' },
      permCodes: ['*']
    })
  }
  if (path === '/admin/user/logout') return ok(null)
  if (path === '/admin/user/captcha') {
    const chars = '23456789ABCDEFGHJKMNPQRSTUVWXYZ'
    const code = Array.from({ length: 4 }, () => chars[Math.floor(Math.random() * chars.length)]).join('')
    const svg =
      '<svg xmlns="http://www.w3.org/2000/svg" width="120" height="40">' +
      '<rect width="120" height="40" fill="#ffffff"/>' +
      '<path d="M0 30L40 8L80 34L120 12" stroke="#c7d2fe" stroke-width="2" fill="none"/>' +
      '<text x="60" y="29" text-anchor="middle" font-family="Arial, sans-serif" font-size="24" ' +
      'font-weight="700" letter-spacing="6" fill="#1d4ed8">' + code + '</text></svg>'
    return ok({ key: `mock-captcha-${Date.now()}`, image: `data:image/svg+xml;base64,${Buffer.from(svg).toString('base64')}` })
  }
  if (path === '/admin/user/login/totp') {
    if (!body.preAuthToken) return fail(400, '登录预授权已过期，请重新登录')
    if (!/^\d{6}$/.test(String(body.code || ''))) return fail(400, '请输入 6 位动态码')
    return ok({
      token: 'mock-jwt-token',
      refreshToken: 'mock-refresh-token',
      user: { id: '10001', username: 'admin', realName: 'Bean', avatar: '' },
      permCodes: ['*']
    })
  }
  if (path === '/admin/config/public') {
    return ok({ configs: { 'system.name': configs['system.name'], 'system.version': configs['system.version'], 'system.copyright': configs['system.copyright'] }, build: { time: new Date().toISOString(), version: '2.0.0' } })
  }
  if (path === '/admin/menu/current') return ok(menus)
  if (path === '/admin/menu/tree' || path === '/admin/menu/list') return ok(menus)
  if (path === '/admin/config') {
    if (method === 'POST') {
      Object.assign(configs, body.configs || body)
      return ok(null, '配置已保存')
    }
    return ok({ configs, build: { time: new Date().toISOString(), version: '2.0.0' } })
  }
  if (path === '/admin/message/unread-count') return ok({ count: messages.filter((m) => !m.read).length })
  if (path === '/admin/message/page') {
    const filtered = messages.filter((m) => {
      if (body.readFlag !== undefined && body.readFlag !== '' && String(m.readFlag) !== String(body.readFlag)) return false
      if (body.msgType && m.msgType !== body.msgType) return false
      if (body.source && m.source !== body.source) return false
      return match(`${m.title} ${m.content}`, body.keyword)
    })
    return ok(paginate(filtered, body))
  }
  if (path === '/admin/message/read') {
    const target = messages.find((m) => m.id === String(body.id))
    if (target) {
      target.read = true
      target.readFlag = 1
    }
    return ok(null, '已标记为已读')
  }

  // 用户
  if (path === '/admin/user/page') {
    const filtered = users.filter(
      (u) =>
        (match(`${u.username} ${u.realName} ${u.phone}`, body.keyword) || match(u.realName, body.realName)) &&
        (body.status === undefined || body.status === '' || u.status === Number(body.status)) &&
        (!body.departmentId || u.departmentId === String(body.departmentId))
    )
    return ok(paginate(filtered, body))
  }
  if (path === '/admin/user/vo' || path === '/admin/user/detail') {
    return ok(users.find((u) => u.id === String(body.id)) || null)
  }
  if (path === '/admin/user' && method === 'POST') {
    const item = { ...body, id: String(Date.now()), status: body.status ?? 1, createTime: new Date().toISOString(), departmentName: body.departmentName || '-', roleNames: body.roleNames || '-' }
    users.unshift(item)
    return ok(item.id, '新增成功')
  }
  if (path === '/admin/user/update') {
    const target = users.find((u) => u.id === String(body.id))
    if (target) Object.assign(target, body)
    return ok(null, '更新成功')
  }
  if (path === '/admin/user/delete') {
    const index = users.findIndex((u) => u.id === String(body.id))
    if (index >= 0) users.splice(index, 1)
    return ok(null, '删除成功')
  }
  if (path === '/admin/user/status') {
    const target = users.find((u) => u.id === String(body.id))
    if (target) target.status = body.status
    return ok(null, '状态已更新')
  }
  if (path === '/admin/user/password' || path === '/admin/user/reset-password') return ok(null, '密码已更新')

  // 角色
  if (path === '/admin/role/page') {
    const filtered = roles.filter((r) => match(`${r.roleName} ${r.roleCode}`, body.keyword))
    return ok(paginate(filtered, body))
  }
  if (path === '/admin/role/list') return ok(roles.filter((r) => r.status === 1))
  if (path === '/admin/role/save' || (path === '/admin/role' && method === 'POST')) {
    const item = { ...body, id: String(Date.now()), userCount: 0, createTime: new Date().toISOString() }
    roles.unshift(item)
    return ok(item.id, '新增成功')
  }
  if (path === '/admin/role/update') {
    const target = roles.find((r) => r.id === String(body.id))
    if (target) Object.assign(target, body)
    return ok(null, '更新成功')
  }
  if (path === '/admin/role/delete') {
    const index = roles.findIndex((r) => r.id === String(body.id))
    if (index >= 0) roles.splice(index, 1)
    return ok(null, '删除成功')
  }

  // 权限 / 组织
  if (path === '/admin/permission/page' || path === '/admin/permission/list') {
    const filtered = permissions.filter((p) => match(`${p.permName} ${p.permCode}`, body.keyword))
    return ok(path.endsWith('list') ? filtered : paginate(filtered, body))
  }
  if (path === '/admin/dept/tree' || path === '/admin/dept/list') {
    const roots = departments.filter((d) => d.parentId === '0')
    const build = (node) => ({ ...node, children: departments.filter((d) => d.parentId === node.id).map(build) })
    return ok(roots.map(build))
  }

  // 微服务管理
  const micro = microAppHandlers(path, method, body)
  if (micro) return micro

  // 日志
  if (path === '/log/operation/page') {
    const filtered = operationLogs.filter(
      (l) => match(`${l.module} ${l.operation} ${l.operatorName}`, body.keyword) &&
        (!body.module || l.module === body.module) &&
        (body.status === undefined || body.status === '' || l.status === Number(body.status))
    )
    return ok(paginate(filtered, body))
  }
  if (path === '/log/operation/detail') return ok(operationLogs.find((l) => l.id === String(body.id)) || null)
  if (path === '/log/exception/page') {
    const filtered = exceptionLogs.filter((l) => match(`${l.exceptionType} ${l.message} ${l.operatorName}`, body.keyword))
    return ok(paginate(filtered, body))
  }
  if (path === '/log/exception/detail') return ok(exceptionLogs.find((l) => l.id === String(body.id)) || null)
  if (path === '/log/access/page') {
    const filtered = accessLogs.filter((l) => match(`${l.username} ${l.realName} ${l.requestUri}`, body.keyword) && (!body.result || l.result === body.result))
    return ok(paginate(filtered, body))
  }

  // 数据仓库
  if (path === '/warehouse/datasource/page' || path === '/warehouse/datasource/list') {
    const filtered = datasources.filter((d) => match(`${d.name} ${d.type} ${d.host}`, body.keyword))
    return ok(path.endsWith('list') ? filtered : paginate(filtered, body))
  }
  if (path === '/warehouse/dataset/page' || path === '/warehouse/dataset/list') {
    const filtered = datasets.filter((d) => match(`${d.name} ${d.groupName}`, body.keyword))
    return ok(path.endsWith('list') ? filtered : paginate(filtered, body))
  }
  if (path === '/warehouse/sync/page' || path === '/warehouse/sync/list') {
    const filtered = syncTasks.filter((t) => match(`${t.name} ${t.sourceTable} ${t.targetTable}`, body.keyword) && (!body.status || t.status === body.status))
    return ok(path.endsWith('list') ? filtered : paginate(filtered, body))
  }
  if (path === '/warehouse/materialized/page' || path === '/warehouse/materialized/list') {
    const filtered = materializedTables.filter((t) => match(`${t.name} ${t.datasetName}`, body.keyword))
    return ok(path.endsWith('list') ? filtered : paginate(filtered, body))
  }
  if (/^\/warehouse\/(sync|materialized)\/(start|stop|restart|refresh)/.test(path)) {
    return ok(null, '指令已下发')
  }

  // BI
  if (path === '/bi/panel/page' || path === '/bi/panel/list') {
    const filtered = panels.filter((p) => match(`${p.name} ${p.folder} ${p.owner}`, body.keyword))
    return ok(path.endsWith('list') ? filtered : paginate(filtered, body))
  }
  if (path === '/bi/template/page' || path === '/bi/template/list') {
    const filtered = templates.filter((t) => match(`${t.name} ${t.category}`, body.keyword))
    return ok(path.endsWith('list') ? filtered : paginate(filtered, body))
  }

  if (path === '/overview') return ok(overview)

  // 角色组管理（V1 /admin/role-group/*）
  if (path === '/admin/role-group/page') {
    const filtered = roleGroups.filter((g) => match(`${g.groupName} ${g.groupCode}`, body.keyword))
    return ok(paginate(filtered, body))
  }
  if (path === '/admin/role-group/list') return ok(roleGroups.filter((g) => g.status === 1))
  if (path === '/admin/role-group/detail') {
    return ok(roleGroups.find((g) => g.id === String(body.id)) || null)
  }
  if (path === '/admin/role-group' && method === 'POST') {
    const item = { ...body, id: String(Date.now()), memberCount: 0, createTime: new Date().toISOString().slice(0, 19).replace('T', ' ') }
    roleGroups.unshift(item)
    return ok(item, '创建成功')
  }
  if (path === '/admin/role-group/update') {
    const idx = roleGroups.findIndex((g) => g.id === String(body.id))
    if (idx >= 0) roleGroups[idx] = { ...roleGroups[idx], ...body }
    return ok(roleGroups[idx] || null, '更新成功')
  }
  if (path === '/admin/role-group/delete') {
    const idx = roleGroups.findIndex((g) => g.id === String(body.id))
    if (idx >= 0) roleGroups.splice(idx, 1)
    return ok(null, '删除成功')
  }
  if (path === '/admin/role-group/batch-delete') {
    const ids = (body.ids || []).map(String)
    for (let i = roleGroups.length - 1; i >= 0; i -= 1) {
      if (ids.includes(roleGroups[i].id)) roleGroups.splice(i, 1)
    }
    return ok(null, `已删除 ${ids.length} 条`)
  }

  // 我的系统消息（V1 /admin/message/*）
  if (path === '/admin/message/read-all') {
    messages.forEach((m) => {
      m.read = true
      m.readFlag = 1
    })
    return ok(null, '全部已读')
  }
  if (path === '/admin/message/delete') {
    const ids = (body.ids || []).map(String)
    for (let i = messages.length - 1; i >= 0; i -= 1) {
      if (ids.includes(messages[i].id)) messages.splice(i, 1)
    }
    return ok(null, '删除成功')
  }
  if (path === '/admin/message/clear') {
    messages.splice(0, messages.length)
    return ok(null, '已清空')
  }

  // 智能监控（V1 monitor/*，POST body 传参）
  if (path === '/warehouse/seatunnel/jobs') {
    const filtered = seatunnelJobs.filter((j) => {
      if (body.status && j.status !== body.status) return false
      return match(`${j.jobName} ${j.jobId}`, body.keyword)
    })
    return ok(paginate(filtered, body))
  }
  if (path === '/warehouse/seatunnel/jobs/detail') {
    return ok(seatunnelJobs.find((j) => j.jobId === String(body.jobId)) || null)
  }
  if (path === '/warehouse/seatunnel/jobs/stop') {
    const job = seatunnelJobs.find((j) => j.jobId === String(body.jobId))
    if (job) job.status = 'STOPPED'
    return ok(null, '作业已停止')
  }
  if (path === '/warehouse/seatunnel/jobs/restart') {
    const job = seatunnelJobs.find((j) => j.jobId === String(body.jobId))
    if (job) job.status = 'RUNNING'
    return ok(null, '作业已重启')
  }

  if (path === '/monitor/rule/page') {
    const filtered = monitorRules.filter((r) => match(`${r.name} ${r.description}`, body.keyword))
    return ok(paginate(filtered, body))
  }
  if (path === '/monitor/rule/detail') {
    return ok(monitorRules.find((r) => r.id === String(body.id)) || null)
  }
  if (path === '/monitor/rule' && method === 'POST') {
    const item = { ...body, id: String(Date.now()), notifiedCount: 0, enabled: 1, createTime: new Date().toISOString().slice(0, 19).replace('T', ' ') }
    monitorRules.unshift(item)
    return ok(item, '创建成功')
  }
  if (path === '/monitor/rule/update') {
    const idx = monitorRules.findIndex((r) => r.id === String(body.id))
    if (idx >= 0) monitorRules[idx] = { ...monitorRules[idx], ...body }
    return ok(monitorRules[idx] || null, '更新成功')
  }
  if (path === '/monitor/rule/delete') {
    const idx = monitorRules.findIndex((r) => r.id === String(body.id))
    if (idx >= 0) monitorRules.splice(idx, 1)
    return ok(null, '删除成功')
  }
  if (path === '/monitor/rule/execute') {
    const rule = monitorRules.find((r) => r.id === String(body.id))
    if (rule) rule.lastExecuteTime = new Date().toISOString().slice(0, 19).replace('T', ' ')
    return ok(null, '已触发执行')
  }
  if (path === '/monitor/rule/toggle') {
    const rule = monitorRules.find((r) => r.id === String(body.id))
    if (rule) rule.enabled = body.enabled ? 1 : 0
    return ok(null, body.enabled ? '已启用' : '已停用')
  }
  if (path === '/monitor/rule/reset-notification-count') {
    const rule = monitorRules.find((r) => r.id === String(body.id))
    if (rule) rule.notifiedCount = 0
    return ok(null, '通知次数已重置')
  }
  if (path === '/monitor/channel/page' || path === '/monitor/channel/list') {
    const filtered = monitorChannels.filter((c) => match(`${c.name} ${c.type}`, body.keyword))
    return ok(path.endsWith('list') ? filtered : paginate(filtered, body))
  }
  if (path === '/monitor/channel/detail') {
    return ok(monitorChannels.find((c) => c.id === String(body.id)) || null)
  }
  if (path === '/monitor/channel' && method === 'POST') {
    const item = { ...body, id: String(Date.now()), enabled: 1, createTime: new Date().toISOString().slice(0, 19).replace('T', ' ') }
    monitorChannels.unshift(item)
    return ok(item, '创建成功')
  }
  if (path === '/monitor/channel/update') {
    const idx = monitorChannels.findIndex((c) => c.id === String(body.id))
    if (idx >= 0) monitorChannels[idx] = { ...monitorChannels[idx], ...body }
    return ok(monitorChannels[idx] || null, '更新成功')
  }
  if (path === '/monitor/channel/delete') {
    const idx = monitorChannels.findIndex((c) => c.id === String(body.id))
    if (idx >= 0) monitorChannels.splice(idx, 1)
    return ok(null, '删除成功')
  }
  if (path === '/monitor/alert-event/page' || path === '/monitor/alert-event/list') {
    const filtered = alertEvents.filter((e) => match(`${e.ruleName} ${e.recipient}`, body.keyword))
    return ok(path.endsWith('list') ? filtered : paginate(filtered, body))
  }
  if (path === '/monitor/history/page') {
    const filtered = notifyHistory.filter((h) => match(`${h.ruleName} ${h.recipient}`, body.keyword))
    return ok(paginate(filtered, body))
  }
  if (path === '/monitor/log/page') {
    const filtered = monitorLogs.filter((l) => match(`${l.module} ${l.message}`, body.keyword))
    return ok(paginate(filtered, body))
  }

  return fail(404, `mock 未实现：${method} ${path}`)
}

export function mockApiPlugin() {
  return {
    name: 'ai-demo-mock-api',
    configureServer(server) {
      server.middlewares.use(async (req, res, next) => {
        if (!req.url?.startsWith('/api/')) return next()
        const url = new URL(req.url, 'http://localhost')
        const path = url.pathname.replace(/^\/api/, '')
        const body = req.method === 'GET' ? Object.fromEntries(url.searchParams) : await readBody(req)
        const result = await handle(path, req.method, body)
        res.setHeader('Content-Type', 'application/json; charset=utf-8')
        res.setHeader('Cache-Control', 'no-store')
        res.statusCode = result.code === 404 ? 200 : 200
        res.end(JSON.stringify(result))
      })
    }
  }
}
