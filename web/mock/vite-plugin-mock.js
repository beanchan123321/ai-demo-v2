import {
  accessLogs,
  alertEvents,
  configs,
  datasets,
  datasetFields,
  datasetGroups,
  datasources,
  defaultMicroApps,
  departments,
  exceptionLogs,
  materializedTables,
  materializedConfigs,
  menus,
  messages,
  monitorChannels,
  monitorLogs,
  monitorRules,
  notifyHistory,
  operationLogs,
  overview,
  panels,
  panelCharts,
  panelLinks,
  panelShares,
  homeScopes,
  permissions,
  roleGroups,
  roles,
  seatunnelJobs,
  syncTasks,
  templates,
  templateUsages,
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

function readRaw(req) {
  return new Promise((resolve) => {
    const chunks = []
    req.on('data', (chunk) => {
      chunks.push(Buffer.isBuffer(chunk) ? chunk : Buffer.from(chunk))
    })
    req.on('end', () => {
      resolve(Buffer.concat(chunks).toString('utf8'))
    })
  })
}

const nowText = () => new Date().toISOString().slice(0, 19).replace('T', ' ')
let mockIdSeq = Date.now()
const uid = () => String((mockIdSeq += 1))
const asArray = (value) => {
  if (Array.isArray(value)) return value
  if (value === undefined || value === null || value === '') return []
  return [value]
}
const idsOf = (value) => asArray(value).map(String)
const fileResponse = (contentType, fileName, content) => ({ __file: true, contentType, fileName, content })

function csvResponse(fileName, headers, rows) {
  const escape = (cell) => `"${String(cell ?? '').replace(/"/g, '""')}"`
  const lines = [headers.map(escape).join(','), ...rows.map((row) => row.map(escape).join(','))]
  return fileResponse('text/csv; charset=utf-8', fileName, `\uFEFF${lines.join('\r\n')}`)
}

function buildTree(list, { idKey = 'id', parentKey = 'parentId', childKey = 'children', root = '0' } = {}) {
  const nodes = list.map((item) => ({ ...item, [childKey]: [] }))
  const index = new Map(nodes.map((item) => [String(item[idKey]), item]))
  const roots = []
  for (const node of nodes) {
    const parentId = String(node[parentKey] ?? root)
    if (parentId === root || !index.has(parentId)) roots.push(node)
    else index.get(parentId)[childKey].push(node)
  }
  const sortNodes = (items) => {
    items.sort((a, b) => (Number(a.sortOrder ?? 0) - Number(b.sortOrder ?? 0)) || String(a[idKey]).localeCompare(String(b[idKey])))
    items.forEach((item) => sortNodes(item[childKey]))
  }
  sortNodes(roots)
  return roots
}

function flattenMenus(nodes, out = []) {
  for (const node of nodes) {
    const { children, ...rest } = node
    out.push({ ...rest, parentId: String(rest.parentId ?? '0') })
    if (Array.isArray(children) && children.length) flattenMenus(children, out)
  }
  return out
}

/** 对齐后端 SeaTunnelJobVO：只暴露实体字段，mock 内部的引擎展示字段不外泄 */
function seatunnelJobView(job) {
  return {
    jobId: job.jobId,
    jobName: job.jobName,
    jobType: job.jobType,
    status: job.status,
    startTime: job.startTime ?? null,
    endTime: job.endTime ?? null,
    readRowCount: job.readRowCount ?? 0,
    writeRowCount: job.writeRowCount ?? 0,
    createTime: job.createTime ?? null
  }
}

/** 后端列表按 create_time 倒序；种子数据的时间可能晚于当前时刻，这里取「不早于当前、且严格大于已有最大值」的时间，保证新记录置顶 */
function nextCreateTime(list) {
  const now = nowText()
  const latest = list.reduce((max, item) => (String(item.createTime ?? '') > max ? String(item.createTime) : max), '')
  if (!latest || latest < now) return now
  const next = new Date(latest.replace(' ', 'T') + 'Z')
  next.setUTCSeconds(next.getUTCSeconds() + 1)
  return next.toISOString().slice(0, 19).replace('T', ' ')
}

/** 菜单改为扁平存储，CRUD 与目录树共用同一份内存数据 */
const menuStore = flattenMenus(menus)
const roleMenuIds = new Map()
const rolePermissionIds = new Map()
const roleUserIds = new Map()
const cdcBatches = new Map()

const allMenuIds = menuStore.map((item) => String(item.id))
const allPermissionIds = permissions.map((item) => String(item.id))
const menuSeed = {
  1: allMenuIds,
  2: ['100', '101', '143', '144', '146'],
  3: ['857', '858', '860'],
  4: ['850', '852', '853', '854', '856'],
  5: ['100', '102', '104', '143', '146'],
  6: ['857', '858']
}
roles.forEach((role) => {
  roleMenuIds.set(String(role.id), menuSeed[role.id] || ['857', '858'])
  rolePermissionIds.set(String(role.id), role.id === '1' ? allPermissionIds : allPermissionIds.slice(0, 4 + Number(role.id)))
  roleUserIds.set(String(role.id), users.filter((u) => String(u.roleIds) === String(role.id)).map((u) => u.id))
})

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

async function handle(path, method, body, ctx = {}) {
  // 新增契约端点优先匹配；未命中时回落到下方历史 mock 分支
  const modern = modernHandlers(path, method, body, ctx)
  if (modern) return modern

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

/* ==================== 新增契约端点（目标：无 404） ==================== */

const CONFIG_PUBLIC_KEYS = ['system.name', 'system.version', 'system.copyright', 'system.icp', 'system.logo']

function publicConfig() {
  const picked = {}
  CONFIG_PUBLIC_KEYS.forEach((key) => {
    picked[key] = configs[key] || ''
  })
  return { configs: picked, build: { time: new Date().toISOString(), version: '2.0.0' } }
}

function departmentView(dept) {
  return { ...dept, name: dept.deptName, deptName: dept.deptName }
}

function datasourceView(ds) {
  return {
    ...ds,
    configuration: ds.configuration || JSON.stringify({ host: ds.host, port: ds.port, database: ds.database, username: ds.username }),
    description: ds.description || (ds.type + ' 数据源'),
    connectionStatus: ds.status === 1 ? 'success' : 'error',
    version: ds.version || '8.0.36',
    createBy: ds.createBy || 'Bean',
    datasetCount: datasets.filter((item) => String(item.datasourceName) === String(ds.name)).length
  }
}

function datasetView(ds) {
  const group = datasetGroups.find((item) => item.groupName === ds.groupName)
  const datasource = datasources.find((item) => item.name === ds.datasourceName)
  return {
    ...ds,
    groupId: ds.groupId || (group ? group.id : '11'),
    datasourceId: ds.datasourceId || (datasource ? datasource.id : '3001'),
    type: ds.type || 'sql',
    info: ds.info || JSON.stringify({ sql: ds.sqlText || '' }),
    dorisTable: ds.dorisTable || '',
    dorisSync: ds.dorisSync === undefined ? 0 : ds.dorisSync,
    createBy: ds.createBy || ds.owner
  }
}

function syncTaskView(task) {
  const datasource = datasources.find((item) => item.id === String(task.sourceDatasourceId))
  return {
    ...task,
    sourceDatasourceId: task.sourceDatasourceId || (datasource ? datasource.id : '3001'),
    sourceDatasourceName: task.sourceDatasourceName || task.sourceName || (datasource ? datasource.name : ''),
    cronExpression: task.cronExpression || task.cron || '',
    lastSyncTime: task.lastSyncTime || task.lastRunTime || '',
    syncCount: task.syncCount === undefined ? task.lastRows || 0 : task.syncCount,
    errorMessage: task.errorMessage || (task.status === 'FAILED' ? '目标表写入失败：字段类型不匹配' : '')
  }
}

function datasetGroupView(group) {
  return {
    id: String(group.id),
    name: group.name || group.groupName,
    pid: String(group.pid === undefined ? group.parentId || '0' : group.pid),
    level: group.level || 1,
    type: group.type || 'group',
    createTime: group.createTime || '',
    datasets: datasets.filter((item) => String(datasetView(item).groupId) === String(group.id)).map(datasetView)
  }
}

function panelView(panel) {
  return {
    ...panel,
    pid: panel.pid || '0',
    level: panel.level || 1,
    nodeType: 'panel',
    status: panel.published ? 'PUBLISHED' : 'DRAFT',
    publishScope: panel.published ? panel.publishScope || 'ALL' : null,
    isHome: panel.isHome || 0,
    isDefault: panel.isDefault || 0,
    createBy: panel.createBy || panel.owner,
    canEdit: true,
    charts: panelCharts.filter((chart) => String(chart.panelId) === String(panel.id))
  }
}

function chartDataOf(chart) {
  const points = ['2026-11-18', '2026-11-19', '2026-11-20', '2026-11-21', '2026-11-22', '2026-11-23']
  const data = points.map((dt, index) => ({ dt, cnt: 120 + index * 37, ratio: Number((0.32 + index * 0.04).toFixed(2)) }))
  return { chartId: chart.id, chartType: chart.chartType, fields: ['dt', 'cnt', 'ratio'], data, rows: data, total: data.length }
}

function syncUserRoleFields(userId) {
  const user = users.find((item) => String(item.id) === String(userId))
  if (!user) return
  const roleIds = []
  const roleNames = []
  roleUserIds.forEach((list, roleId) => {
    if (list.includes(String(userId))) {
      roleIds.push(roleId)
      const role = roles.find((item) => String(item.id) === String(roleId))
      if (role) roleNames.push(role.roleName)
    }
  })
  user.roleIds = roleIds.join(',')
  user.roleNames = roleNames.join(',')
}

function findById(list, id) {
  return list.find((item) => String(item.id) === String(id))
}

function modernHandlers(path, method, body, ctx) {
  const params = body || {}
  const raw = ctx && ctx.raw ? ctx.raw : ''

  /* ---------------- 系统配置 ---------------- */

  if (path === '/admin/config/public') return ok(publicConfig())
  if (path === '/admin/config/logo' && method === 'POST') {
    const url = '/mock/uploads/logo-' + Date.now() + '.png'
    configs['system.logo'] = url
    return ok({ url, size: raw ? raw.length : 0, contentType: ctx && ctx.contentType ? ctx.contentType : '' }, 'Logo 已上传')
  }

  /* ---------------- 菜单管理 ---------------- */

  if (path === '/admin/menu' && method === 'POST') {
    if (!params.menuName) return fail(400, '菜单名称不能为空')
    const item = {
      id: uid(),
      parentId: String(params.parentId === undefined ? '0' : params.parentId),
      menuName: params.menuName,
      menuType: params.menuType === undefined ? 1 : Number(params.menuType),
      path: params.path || '',
      component: params.component || '',
      icon: params.icon || '',
      sortOrder: params.sortOrder === undefined ? 99 : Number(params.sortOrder),
      status: params.status === undefined ? 1 : Number(params.status),
      visible: params.visible === undefined ? 1 : Number(params.visible)
    }
    menuStore.push(item)
    return ok(item.id, '新增成功')
  }
  if (path === '/admin/menu/update' && method === 'POST') {
    const target = findById(menuStore, params.id)
    if (!target) return fail(404, '菜单不存在')
    if (params.menuName !== undefined) target.menuName = params.menuName
    if (params.parentId !== undefined) target.parentId = String(params.parentId)
    if (params.menuType !== undefined) target.menuType = Number(params.menuType)
    if (params.path !== undefined) target.path = params.path
    if (params.component !== undefined) target.component = params.component
    if (params.icon !== undefined) target.icon = params.icon
    if (params.sortOrder !== undefined) target.sortOrder = Number(params.sortOrder)
    if (params.status !== undefined) target.status = Number(params.status)
    if (params.visible !== undefined) target.visible = Number(params.visible)
    return ok(null, '更新成功')
  }
  if (path === '/admin/menu/delete' && method === 'POST') {
    const target = findById(menuStore, params.id)
    if (!target) return fail(404, '菜单不存在')
    if (menuStore.some((item) => String(item.parentId) === String(params.id))) return fail(400, '存在子菜单，无法删除')
    const index = menuStore.findIndex((item) => String(item.id) === String(params.id))
    menuStore.splice(index, 1)
    return ok(null, '删除成功')
  }
  if (path === '/admin/menu/detail' && method === 'POST') {
    const target = findById(menuStore, params.id)
    return target ? ok(target) : fail(404, '菜单不存在')
  }
  if (path === '/admin/menu/tree' || path === '/admin/menu/current') {
    return ok(buildTree(menuStore))
  }
  if (path === '/admin/menu/list') return ok(menuStore)

  /* ---------------- 部门管理 ---------------- */

  if (path === '/admin/dept' && method === 'POST') {
    const deptName = params.deptName || params.name
    if (!deptName) return fail(400, '部门名称不能为空')
    const item = {
      id: uid(),
      parentId: String(params.parentId === undefined ? '0' : params.parentId),
      deptName,
      deptCode: params.deptCode || 'D' + Date.now(),
      leader: params.leader || '',
      phone: params.phone || '',
      email: params.email || '',
      deptType: params.deptType || '职能部门',
      status: params.status === undefined ? 1 : Number(params.status),
      sortOrder: params.sortOrder === undefined ? 99 : Number(params.sortOrder),
      createTime: nowText()
    }
    departments.push(item)
    return ok(item.id, '新增成功')
  }
  if (path === '/admin/dept/update' && method === 'POST') {
    const target = findById(departments, params.id)
    if (!target) return fail(404, '部门不存在')
    const deptName = params.deptName || params.name
    if (deptName) target.deptName = deptName
    if (params.parentId !== undefined) target.parentId = String(params.parentId)
    if (params.deptCode !== undefined) target.deptCode = params.deptCode
    if (params.leader !== undefined) target.leader = params.leader
    if (params.phone !== undefined) target.phone = params.phone
    if (params.email !== undefined) target.email = params.email
    if (params.deptType !== undefined) target.deptType = params.deptType
    if (params.status !== undefined) target.status = Number(params.status)
    if (params.sortOrder !== undefined) target.sortOrder = Number(params.sortOrder)
    return ok(null, '更新成功')
  }
  if (path === '/admin/dept/delete' && method === 'POST') {
    const target = findById(departments, params.id)
    if (!target) return fail(404, '部门不存在')
    if (departments.some((item) => String(item.parentId) === String(params.id))) return fail(400, '存在下级部门，无法删除')
    if (users.some((user) => String(user.departmentId) === String(params.id))) return fail(400, '部门下存在用户，无法删除')
    const index = departments.findIndex((item) => String(item.id) === String(params.id))
    departments.splice(index, 1)
    return ok(null, '删除成功')
  }
  if (path === '/admin/dept/detail' && method === 'POST') {
    const target = findById(departments, params.id)
    return target ? ok(departmentView(target)) : fail(404, '部门不存在')
  }
  if (path === '/admin/dept/tree') {
    return ok(buildTree(departments.map(departmentView)))
  }
  if (path === '/admin/dept/list') {
    return ok(departments.filter((item) => match(item.deptName, params.name) && (params.status === undefined || params.status === '' || Number(item.status) === Number(params.status))).map(departmentView))
  }
  if (path === '/admin/dept/import' && method === 'POST') {
    const deptName = '批量导入部门'
    if (!departments.some((item) => item.deptName === deptName)) {
      departments.push({ id: uid(), parentId: '1', deptName, deptCode: 'IMP' + Date.now(), leader: 'Bean', phone: '', email: '', deptType: '职能部门', status: 1, sortOrder: 99, createTime: nowText() })
    }
    return ok({ total: 2, success: 1, fail: 1, errors: [{ row: 3, deptName: '重复部门', reason: '部门名称已存在' }] }, '导入完成')
  }
  if (path === '/admin/dept/import/template' && method === 'GET') {
    return csvResponse('部门导入模板.csv', ['部门名称', '上级部门', '负责人', '联系电话', '邮箱'], [['示例部门', '平台研发中心', 'Bean', '13800000000', 'dept@aidemo.cn']])
  }

  /* ---------------- 权限管理 ---------------- */

  if (path === '/admin/permission/page' && method === 'POST') {
    const filtered = permissions.filter((item) => match(item.permName + ' ' + item.permCode, params.keyword) && (!params.menuId || String(item.menuId) === String(params.menuId)))
    return ok(paginate(filtered, params))
  }
  if (path === '/admin/permission/list') {
    return ok(permissions.filter((item) => (!params.menuId || String(item.menuId) === String(params.menuId))))
  }
  if (path === '/admin/permission/menu' && method === 'POST') {
    if (!params.menuId) return fail(400, '菜单ID不能为空')
    return ok(permissions.filter((item) => String(item.menuId) === String(params.menuId)))
  }
  if (path === '/admin/permission/detail' && method === 'POST') {
    const target = findById(permissions, params.id)
    return target ? ok(target) : fail(404, '权限不存在')
  }
  if (path === '/admin/permission' && method === 'POST') {
    if (!params.permName) return fail(400, '权限名称不能为空')
    if (!params.permCode) return fail(400, '权限编码不能为空')
    if (permissions.some((item) => item.permCode === params.permCode)) return fail(400, '权限编码已存在')
    const item = {
      id: uid(),
      menuId: String(params.menuId || '101'),
      permName: params.permName,
      permCode: params.permCode,
      permType: params.permType === undefined ? 1 : Number(params.permType),
      apiPath: params.apiPath || '',
      description: params.description || '',
      status: params.status === undefined ? 1 : Number(params.status),
      createTime: nowText()
    }
    permissions.push(item)
    return ok(item.id, '新增成功')
  }
  if (path === '/admin/permission/update' && method === 'POST') {
    const target = findById(permissions, params.id)
    if (!target) return fail(404, '权限不存在')
    Object.assign(target, params, { id: target.id, menuId: params.menuId === undefined ? target.menuId : String(params.menuId) })
    return ok(null, '更新成功')
  }
  if (path === '/admin/permission/delete' && method === 'POST') {
    const index = permissions.findIndex((item) => String(item.id) === String(params.id))
    if (index < 0) return fail(404, '权限不存在')
    permissions.splice(index, 1)
    return ok(null, '删除成功')
  }

  /* ---------------- 角色管理 ---------------- */

  if (path === '/admin/role/page' && method === 'POST') {
    const filtered = roles.filter((item) => match(item.roleName + ' ' + item.roleCode, params.keyword) && (params.status === undefined || params.status === '' || Number(item.status) === Number(params.status)))
    return ok(paginate(filtered, params))
  }
  if (path === '/admin/role/list') return ok(roles.filter((item) => Number(item.status) === 1))
  if (path === '/admin/role/baseDetail' && method === 'POST') {
    const role = findById(roles, params.id)
    if (!role) return fail(404, '角色不存在')
    const dept = findById(departments, role.deptId)
    return ok({
      ...role,
      deptName: dept ? dept.deptName : '',
      userCount: (roleUserIds.get(String(role.id)) || []).length,
      menuCount: (roleMenuIds.get(String(role.id)) || []).length,
      permissionCount: (rolePermissionIds.get(String(role.id)) || []).length
    })
  }
  if (path === '/admin/role/detail' && method === 'POST') {
    const role = findById(roles, params.id)
    return role ? ok(role) : fail(404, '角色不存在')
  }
  if (path === '/admin/role/menus/query' && method === 'POST') {
    const roleId = String(params.roleId || params.id || '')
    if (!roleId) return fail(400, '角色ID不能为空')
    return ok(roleMenuIds.get(roleId) || [])
  }
  if (path === '/admin/role/menus' && method === 'POST') {
    const roleId = String(params.roleId || params.id || '')
    if (!roleId) return fail(400, '角色ID不能为空')
    if (!findById(roles, roleId)) return fail(404, '角色不存在')
    roleMenuIds.set(roleId, idsOf(params.menuIds === undefined ? params.ids : params.menuIds))
    return ok(null, '菜单授权已保存')
  }
  if (path === '/admin/role/permissions/query' && method === 'POST') {
    const roleId = String(params.roleId || params.id || '')
    if (!roleId) return fail(400, '角色ID不能为空')
    return ok(rolePermissionIds.get(roleId) || [])
  }
  if (path === '/admin/role/permissions' && method === 'POST') {
    const roleId = String(params.roleId || params.id || '')
    if (!roleId) return fail(400, '角色ID不能为空')
    if (!findById(roles, roleId)) return fail(404, '角色不存在')
    rolePermissionIds.set(roleId, idsOf(params.permissionIds === undefined ? params.ids : params.permissionIds))
    return ok(null, '权限授权已保存')
  }
  if (path === '/admin/role/users/query' && method === 'POST') {
    const roleId = String(params.roleId || params.id || '')
    if (!roleId) return fail(400, '角色ID不能为空')
    return ok(roleUserIds.get(roleId) || [])
  }
  if (path === '/admin/role/users' && method === 'POST') {
    const roleId = String(params.roleId || params.id || '')
    if (!roleId) return fail(400, '角色ID不能为空')
    if (!findById(roles, roleId)) return fail(404, '角色不存在')
    const next = idsOf(params.userIds === undefined ? params.ids : params.userIds)
    roleUserIds.set(roleId, next)
    next.forEach(syncUserRoleFields)
    users.filter((user) => String(user.roleIds) === roleId).forEach((user) => syncUserRoleFields(user.id))
    return ok(null, '用户授权已保存')
  }
  if (path === '/admin/role' && method === 'POST') {
    if (!params.roleName) return fail(400, '角色名称不能为空')
    if (!params.roleCode) return fail(400, '角色编码不能为空')
    if (roles.some((item) => item.roleCode === params.roleCode)) return fail(400, '角色编码已存在')
    const item = {
      id: uid(),
      roleName: params.roleName,
      roleCode: params.roleCode,
      description: params.description || '',
      deptId: params.deptId || null,
      sortOrder: params.sortOrder === undefined ? 99 : Number(params.sortOrder),
      status: params.status === undefined ? 1 : Number(params.status),
      userCount: 0,
      createTime: nowText()
    }
    roles.push(item)
    roleMenuIds.set(String(item.id), [])
    rolePermissionIds.set(String(item.id), [])
    roleUserIds.set(String(item.id), [])
    return ok(item.id, '新增成功')
  }
  if (path === '/admin/role/save') {
    return modernHandlers('/admin/role', 'POST', params, ctx)
  }
  if (path === '/admin/role/update' && method === 'POST') {
    const target = findById(roles, params.id)
    if (!target) return fail(404, '角色不存在')
    Object.assign(target, params, { id: target.id })
    return ok(null, '更新成功')
  }
  if (path === '/admin/role/delete' && method === 'POST') {
    const roleId = String(params.id)
    if (roleId === '1') return fail(403, '内置超级管理员角色不允许删除')
    const index = roles.findIndex((item) => String(item.id) === roleId)
    if (index < 0) return fail(404, '角色不存在')
    roles.splice(index, 1)
    roleMenuIds.delete(roleId)
    rolePermissionIds.delete(roleId)
    roleUserIds.delete(roleId)
    return ok(null, '删除成功')
  }
  /* ---------------- 用户管理 ---------------- */

  if (path === '/admin/user/page') {
    const filtered = users.filter((user) => {
      const keywordHit = match(user.username + ' ' + user.realName + ' ' + user.phone + ' ' + user.email, params.keyword || params.username)
      const statusHit = params.status === undefined || params.status === '' || Number(user.status) === Number(params.status)
      const deptHit = !params.departmentId || String(user.departmentId) === String(params.departmentId)
      const roleHit = !params.roleId || String(user.roleIds || '').split(',').includes(String(params.roleId))
      return keywordHit && statusHit && deptHit && roleHit
    })
    return ok(paginate(filtered, params))
  }
  if (path === '/admin/user/vo' || path === '/admin/user/detail') {
    const target = findById(users, params.id)
    return target ? ok(target) : fail(404, '用户不存在')
  }
  if (path === '/admin/user' && method === 'POST') {
    if (!params.username) return fail(400, '用户名不能为空')
    if (users.some((user) => user.username === params.username)) return fail(400, '用户名已存在')
    if (params.password && String(params.password).length < 8) return fail(400, '密码长度不能少于8位')
    const dept = findById(departments, params.departmentId)
    const roleIds = idsOf(params.roleIds)
    const roleNames = roles.filter((role) => roleIds.includes(String(role.id))).map((role) => role.roleName)
    const item = {
      id: uid(),
      username: params.username,
      realName: params.realName || params.username,
      phone: params.phone || '',
      email: params.email || '',
      gender: params.gender === undefined ? 0 : Number(params.gender),
      departmentId: params.departmentId ? String(params.departmentId) : '',
      departmentName: dept ? dept.deptName : '',
      post: params.post || '',
      roleIds: roleIds.join(','),
      roleNames: roleNames.join(','),
      status: params.status === undefined ? 1 : Number(params.status),
      lastLoginTime: '',
      lastLoginIp: '',
      createTime: nowText()
    }
    users.unshift(item)
    roleIds.forEach((roleId) => {
      const list = roleUserIds.get(roleId) || []
      if (!list.includes(String(item.id))) list.push(String(item.id))
      roleUserIds.set(roleId, list)
    })
    return ok(item.id, '新增成功')
  }
  if (path === '/admin/user/update' && method === 'POST') {
    const target = findById(users, params.id)
    if (!target) return fail(404, '用户不存在')
    const dept = params.departmentId ? findById(departments, params.departmentId) : null
    const roleIds = params.roleIds === undefined ? null : idsOf(params.roleIds)
    Object.assign(target, params, { id: target.id })
    if (dept) {
      target.departmentId = String(dept.id)
      target.departmentName = dept.deptName
    }
    if (roleIds) {
      target.roleIds = roleIds.join(',')
      target.roleNames = roles.filter((role) => roleIds.includes(String(role.id))).map((role) => role.roleName).join(',')
      roleUserIds.forEach((list, roleId) => {
        const next = list.filter((userId) => userId !== String(target.id))
        if (roleIds.includes(roleId)) next.push(String(target.id))
        roleUserIds.set(roleId, next)
      })
    }
    return ok(null, '更新成功')
  }
  if (path === '/admin/user/delete' && method === 'POST') {
    if (String(params.id) === '10001') return fail(403, '内置管理员账号不允许删除')
    const index = users.findIndex((user) => String(user.id) === String(params.id))
    if (index < 0) return fail(404, '用户不存在')
    users.splice(index, 1)
    roleUserIds.forEach((list, roleId) => roleUserIds.set(roleId, list.filter((userId) => userId !== String(params.id))))
    return ok(null, '删除成功')
  }
  if (path === '/admin/user/batch-delete' && method === 'POST') {
    const ids = idsOf(params.ids === undefined ? params : params.ids)
    if (ids.includes('10001')) return fail(403, '内置管理员账号不允许删除')
    for (let index = users.length - 1; index >= 0; index -= 1) {
      if (ids.includes(String(users[index].id))) users.splice(index, 1)
    }
    roleUserIds.forEach((list, roleId) => roleUserIds.set(roleId, list.filter((userId) => !ids.includes(userId))))
    return ok({ deleted: ids.length }, '批量删除成功')
  }
  if (path === '/admin/user/export' && method === 'POST') {
    return ok({ taskId: uid(), fileName: '用户列表-' + Date.now() + '.xlsx', total: users.length, status: 'SUCCESS' }, '导出任务已生成')
  }
  if (path === '/admin/user/status' && method === 'POST') {
    const target = findById(users, params.id)
    if (!target) return fail(404, '用户不存在')
    if (String(target.id) === '10001' && Number(params.status) === 0) return fail(403, '内置管理员账号不允许停用')
    target.status = Number(params.status)
    return ok(null, Number(params.status) === 1 ? '已启用' : '已停用')
  }
  if (path === '/admin/user/reset-password' && method === 'POST') {
    const target = findById(users, params.id)
    if (!target) return fail(404, '用户不存在')
    if (params.newPassword && String(params.newPassword).length < 8) return fail(400, '密码长度不能少于8位')
    return ok(null, '密码已重置')
  }
  if (path === '/admin/user/password' && method === 'POST') {
    if (params.newPassword && String(params.newPassword).length < 8) return fail(400, '密码长度不能少于8位')
    return ok(null, '密码已更新')
  }
  if (path === '/admin/user/import/template' && method === 'GET') {
    return csvResponse('用户导入模板.csv', ['用户名', '真实姓名', '手机号', '邮箱', '部门', '角色编码'], [['user_demo', '演示用户', '13800001234', 'demo@aidemo.cn', '平台研发中心', 'BIZ_OPS']])
  }
  if (path === '/admin/user/import' && method === 'POST') {
    let imported = 0
    if (!users.some((user) => user.username === 'import_user')) {
      users.unshift({
        id: uid(), username: 'import_user', realName: '导入用户', phone: '13800009999', email: 'import@aidemo.cn', gender: 0,
        departmentId: '2', departmentName: '平台研发中心', post: '导入岗位', roleIds: '3', roleNames: '业务运营', status: 1,
        lastLoginTime: '', lastLoginIp: '', createTime: nowText()
      })
      imported = 1
    }
    return ok({ total: 2, success: imported, fail: 2 - imported, errors: imported ? [{ row: 3, username: 'bad_user', reason: '角色编码不存在' }] : [] }, '导入完成')
  }

  /* ---------------- 数据仓库：数据源 ---------------- */

  if (path === '/warehouse/datasource/list') {
    const filtered = datasources.filter((ds) => match(ds.name + ' ' + ds.type + ' ' + ds.host, params.keyword) && (!params.type || ds.type === params.type))
    return ok(paginate(filtered.map(datasourceView), params))
  }
  if (path === '/warehouse/datasource/base' && method === 'POST') {
    return ok(datasources.map((ds) => ({ id: ds.id, name: ds.name, type: ds.type, status: ds.status, connectionStatus: ds.status === 1 ? 'success' : 'error' })))
  }
  if (path === '/warehouse/datasource/detail' && method === 'POST') {
    const ds = findById(datasources, params.id)
    if (!ds) return fail(404, '数据源不存在')
    const refs = datasets.filter((item) => String(item.datasourceName) === String(ds.name)).map(datasetView)
    return ok({ ...datasourceView(ds), datasets: refs, references: refs })
  }
  if (path === '/warehouse/datasource/copy' && method === 'POST') {
    const ds = findById(datasources, params.id)
    if (!ds) return fail(404, '数据源不存在')
    const copy = { ...ds, id: uid(), name: ds.name + '（副本）', status: 0, lastTestTime: '', createTime: nowText() }
    datasources.push(copy)
    return ok(copy.id, '复制成功')
  }
  if (path === '/warehouse/datasource/add' && method === 'POST') {
    if (!params.name) return fail(400, '数据源名称不能为空')
    if (datasources.some((ds) => ds.name === params.name)) return fail(400, '数据源名称已存在')
    const item = {
      id: uid(),
      name: params.name,
      type: params.type || 'mysql',
      host: params.host || '',
      port: params.port || 3306,
      database: params.database || '',
      username: params.username || '',
      configuration: typeof params.configuration === 'string' ? params.configuration : JSON.stringify(params.configuration || {}),
      description: params.description || '',
      status: 1,
      lastTestTime: nowText(),
      createTime: nowText()
    }
    datasources.push(item)
    return ok(item.id, '新增成功')
  }
  if (path === '/warehouse/datasource/update' && method === 'POST') {
    const target = findById(datasources, params.id)
    if (!target) return fail(404, '数据源不存在')
    const next = { ...params, id: target.id }
    if (params.configuration && typeof params.configuration !== 'string') next.configuration = JSON.stringify(params.configuration)
    Object.assign(target, next)
    return ok(null, '更新成功')
  }
  if (path === '/warehouse/datasource/delete' && method === 'POST') {
    const target = findById(datasources, params.id)
    if (!target) return fail(404, '数据源不存在')
    if (datasets.some((item) => String(item.datasourceName) === String(target.name))) return fail(400, '数据源已被数据集引用，无法删除')
    datasources.splice(datasources.indexOf(target), 1)
    return ok(null, '删除成功')
  }
  if (path === '/warehouse/datasource/validate' && method === 'POST') {
    if (!params.type && !params.configuration && !params.host) return fail(400, '缺少连接配置')
    return ok({ success: true, message: '连接成功', latencyMs: 18 + Math.floor(Math.random() * 40) })
  }
  if (path === '/warehouse/datasource/validate/saved' && method === 'POST') {
    const target = findById(datasources, params.id)
    if (!target) return fail(404, '数据源不存在')
    if (Number(target.status) === 0) return fail(400, '连接失败：数据源已停用或不可达')
    target.lastTestTime = nowText()
    return ok({ success: true, message: '连接成功', latencyMs: 25 })
  }
  if (path === '/warehouse/datasource/api-test-all' && method === 'POST') {
    if (!findById(datasources, params.id)) return fail(404, '数据源不存在')
    return ok([
      { name: '用户列表接口', url: '/api/user/list', status: 'SUCCESS', durationMs: 42 },
      { name: '订单接口', url: '/api/order/list', status: 'FAILED', durationMs: 3000, errorMessage: '响应超时' }
    ])
  }
  if (path === '/warehouse/datasource/api-structure' && method === 'POST') {
    if (!findById(datasources, params.id)) return fail(404, '数据源不存在')
    return ok(JSON.stringify({ code: 0, data: { records: [{ id: 1, name: '示例记录' }], total: 1 } }))
  }
  if (path === '/warehouse/datasource/api-refresh' && method === 'POST') {
    const target = findById(datasources, params.id)
    if (!target) return fail(404, '数据源不存在')
    target.lastTestTime = nowText()
    return ok({ id: target.id, refreshed: true, tableCount: 6, time: nowText() })
  }
  if (path === '/warehouse/datasource/tables' && method === 'POST') {
    return ok([
      { name: 'sys_user', comment: '用户表' },
      { name: 'sys_dept', comment: '部门表' },
      { name: 'sys_operation_log', comment: '操作日志表' },
      { name: 'dw_dataset_table', comment: '数据集表' }
    ])
  }
  if (path === '/warehouse/datasource/tableFields' && method === 'POST') {
    return ok([
      { name: 'id', type: 'bigint', comment: '主键' },
      { name: 'name', type: 'varchar(100)', comment: '名称' },
      { name: 'status', type: 'tinyint', comment: '状态' },
      { name: 'create_time', type: 'datetime', comment: '创建时间' }
    ])
  }
  if (path === '/warehouse/datasource/import-template' && method === 'GET') {
    return csvResponse('数据源导入模板.csv', ['名称', '类型', '主机', '端口', '数据库', '用户名'], [['示例数据源', 'mysql', '10.20.8.1', '3306', 'demo', 'ai_user']])
  }
  if (path === '/warehouse/datasource/import-excel' && method === 'POST') {
    let imported = 0
    if (!datasources.some((ds) => ds.name === '批量导入数据源')) {
      datasources.push({ id: uid(), name: '批量导入数据源', type: 'mysql', host: '10.20.8.99', port: 3306, database: 'import_db', username: 'ai_user', status: 0, lastTestTime: '', createTime: nowText() })
      imported = 1
    }
    return ok({ total: 2, success: imported, fail: 2 - imported, errors: imported ? [{ row: 3, name: '重复数据源', reason: '名称已存在' }] : [] }, '导入完成')
  }
  if (path === '/warehouse/datasource/types' && method === 'GET') {
    return ok([
      { value: 'mysql', label: 'MySQL' },
      { value: 'doris', label: 'Doris' },
      { value: 'postgresql', label: 'PostgreSQL' },
      { value: 'api', label: 'API' }
    ])
  }
  if (path === '/warehouse/datasource/test' && method === 'POST') {
    const target = findById(datasources, params.id)
    if (!target) return fail(404, '数据源不存在')
    target.lastTestTime = nowText()
    return ok({ success: true, message: '连接成功', latencyMs: 21 })
  }

  /* ---------------- 数据仓库：数据集分组 ---------------- */

  if (path === '/warehouse/dataset/group/tree' && method === 'GET') {
    return ok(buildTree(datasetGroups.map(datasetGroupView), { parentKey: 'pid' }))
  }
  if (path === '/warehouse/dataset/group/save' && method === 'POST') {
    const name = params.name || params.groupName
    if (!name) return fail(400, '分组名称不能为空')
    const item = {
      id: uid(),
      name,
      groupName: name,
      pid: String(params.pid === undefined ? '0' : params.pid),
      parentId: String(params.pid === undefined ? '0' : params.pid),
      level: 1,
      type: params.type || 'group',
      sortOrder: params.sortOrder === undefined ? 99 : Number(params.sortOrder),
      createTime: nowText()
    }
    datasetGroups.push(item)
    return ok(item.id, '新增成功')
  }
  if (path === '/warehouse/dataset/group/update' && method === 'POST') {
    const target = findById(datasetGroups, params.id)
    if (!target) return fail(404, '分组不存在')
    const name = params.name || params.groupName
    if (name) {
      const previous = target.name || target.groupName
      target.name = name
      target.groupName = name
      datasets.forEach((item) => {
        if (item.groupName === previous) item.groupName = name
      })
    }
    if (params.pid !== undefined) {
      target.pid = String(params.pid)
      target.parentId = String(params.pid)
    }
    return ok(null, '更新成功')
  }
  if (path === '/warehouse/dataset/group/delete' && method === 'POST') {
    const target = findById(datasetGroups, params.id)
    if (!target) return fail(404, '分组不存在')
    if (datasetGroups.some((item) => String(item.parentId || item.pid) === String(params.id))) return fail(400, '存在子分组，无法删除')
    if (datasets.some((item) => String(datasetView(item).groupId) === String(params.id))) return fail(400, '分组下存在数据集，无法删除')
    datasetGroups.splice(datasetGroups.indexOf(target), 1)
    return ok(null, '删除成功')
  }

  /* ---------------- 数据仓库：数据集 ---------------- */

  if (path === '/warehouse/dataset/list' && method === 'POST') {
    const filtered = datasets.filter((ds) => {
      const keywordHit = match(ds.name + ' ' + ds.groupName + ' ' + ds.owner, params.keyword)
      const groupHit = !params.groupId || String(datasetView(ds).groupId) === String(params.groupId)
      const typeHit = !params.type || datasetView(ds).type === params.type
      const statusHit = params.status === undefined || params.status === '' || Number(ds.status) === Number(params.status)
      return keywordHit && groupHit && typeHit && statusHit
    })
    return ok(paginate(filtered.map(datasetView), params))
  }
  if (path === '/warehouse/dataset/page') {
    const filtered = datasets.filter((ds) => match(ds.name + ' ' + ds.groupName, params.keyword))
    return ok(paginate(filtered, params))
  }
  if (path === '/warehouse/dataset/detail' && method === 'POST') {
    const target = findById(datasets, params.id)
    if (!target) return fail(404, '数据集不存在')
    return ok({ ...datasetView(target), fields: datasetFields.filter((field) => String(field.tableId) === String(target.id)) })
  }
  if (path === '/warehouse/dataset/listByGroup' && method === 'POST') {
    if (!params.groupId) return fail(400, '分组ID不能为空')
    return ok(datasets.filter((ds) => String(datasetView(ds).groupId) === String(params.groupId)).map(datasetView))
  }
  if (path === '/warehouse/dataset/save' && method === 'POST') {
    if (!params.name) return fail(400, '数据集名称不能为空')
    if (!params.groupId) return fail(400, '分组ID不能为空')
    if (!params.datasourceId) return fail(400, '数据源ID不能为空')
    const datasource = findById(datasources, params.datasourceId)
    const group = findById(datasetGroups, params.groupId)
    const item = {
      id: uid(),
      name: params.name,
      groupId: String(params.groupId),
      groupName: group ? group.groupName : '未分组',
      datasourceId: String(params.datasourceId),
      datasourceName: datasource ? datasource.name : '',
      type: params.type || 'sql',
      info: typeof params.info === 'string' ? params.info : JSON.stringify(params.info || {}),
      sqlText: params.sqlText || '',
      rowCount: 0,
      status: 1,
      owner: params.createBy || 'Bean',
      dorisTable: '',
      dorisSync: 0,
      updateTime: nowText(),
      createTime: nowText()
    }
    datasets.unshift(item)
    return ok(item.id, '保存成功')
  }
  if (path === '/warehouse/dataset/update' && method === 'POST') {
    const target = findById(datasets, params.id)
    if (!target) return fail(404, '数据集不存在')
    const next = { ...params, id: target.id }
    if (params.groupId) {
      const group = findById(datasetGroups, params.groupId)
      next.groupId = String(params.groupId)
      if (group) next.groupName = group.groupName
    }
    if (params.datasourceId) {
      const datasource = findById(datasources, params.datasourceId)
      next.datasourceId = String(params.datasourceId)
      if (datasource) next.datasourceName = datasource.name
    }
    if (params.info && typeof params.info !== 'string') next.info = JSON.stringify(params.info)
    Object.assign(target, next)
    return ok(null, '更新成功')
  }
  if (path === '/warehouse/dataset/delete' && method === 'POST') {
    const target = findById(datasets, params.id)
    if (!target) return fail(404, '数据集不存在')
    if (panelCharts.some((chart) => String(chart.tableId) === String(target.id))) return fail(400, '数据集已被大屏图表引用，无法删除')
    datasets.splice(datasets.indexOf(target), 1)
    for (let index = datasetFields.length - 1; index >= 0; index -= 1) {
      if (String(datasetFields[index].tableId) === String(target.id)) datasetFields.splice(index, 1)
    }
    return ok(null, '删除成功')
  }
  if (path === '/warehouse/dataset/preview' && method === 'POST') {
    const datasetId = params.tableId || params.id || params.datasetId
    const target = findById(datasets, datasetId)
    if (!target) return fail(404, '数据集不存在')
    const fields = datasetFields.filter((field) => String(field.tableId) === String(target.id))
    const rows = Array.from({ length: 8 }, (_, index) => ({
      dt: '2026-11-' + String(16 + index).padStart(2, '0'),
      cnt: 120 + index * 37,
      dimension: ['华东', '华南', '华北', '西南'][index % 4],
      metric: 1000 + index * 83,
      ratio: Number((0.32 + index * 0.04).toFixed(2)),
      updated_at: nowText()
    }))
    return ok({ fields, columns: fields.map((field) => field.name), rows, data: rows, total: rows.length, sql: target.sqlText })
  }
  if (path === '/warehouse/dataset/export' && method === 'POST') {
    const target = findById(datasets, params.id)
    if (!target) return fail(404, '数据集不存在')
    return ok({ taskId: uid(), fileName: target.name + '-' + Date.now() + '.xlsx', rowCount: target.rowCount, status: 'SUCCESS' }, '导出任务已生成')
  }
  if (path === '/warehouse/dataset/fields' && method === 'POST') {
    const tableId = params.tableId || params.id
    if (!tableId) return fail(400, '数据集ID不能为空')
    return ok(datasetFields.filter((field) => String(field.tableId) === String(tableId)))
  }
  if (path === '/warehouse/dataset/fields/copy' && method === 'POST') {
    const field = findById(datasetFields, params.fieldId)
    if (!field) return fail(404, '字段不存在')
    const copy = { ...field, id: uid(), name: field.name + '_copy', originName: field.originName, extField: 1, isPrimary: 0 }
    datasetFields.push(copy)
    return ok(copy, '字段已复制')
  }
  if (path === '/warehouse/dataset/fields/calc/save' && method === 'POST') {
    if (!params.tableId) return fail(400, '数据集ID不能为空')
    if (!params.name) return fail(400, '计算字段名称不能为空')
    if (!params.expression) return fail(400, '计算表达式不能为空')
    const field = {
      id: uid(), tableId: String(params.tableId), originName: params.name, name: params.name,
      displayName: params.displayName || params.name, groupType: 'metric', type: params.type || 'double',
      deType: 1, checked: 1, columnIndex: 99, extField: 1, fieldLength: null, isPrimary: 0,
      expression: params.expression, createTime: nowText()
    }
    datasetFields.push(field)
    return ok(field, '计算字段已保存')
  }
  if (path === '/warehouse/dataset/fields/calc/validate' && method === 'POST') {
    if (!params.expression) return fail(400, '计算表达式不能为空')
    if (/[;]|drop\s|delete\s/i.test(String(params.expression))) return fail(400, '表达式包含非法关键字')
    return ok({ valid: true, message: '表达式校验通过', sample: 42.5 })
  }
  if (path === '/warehouse/dataset/fields/batchEdit' && method === 'POST') {
    const list = asArray(params.fields)
    let updated = 0
    list.forEach((patch) => {
      const field = findById(datasetFields, patch.id)
      if (field) {
        Object.assign(field, patch, { id: field.id, tableId: field.tableId })
        updated += 1
      }
    })
    return ok({ updated }, '批量更新成功')
  }
  if (path === '/warehouse/dataset/fields/delete' && method === 'POST') {
    const fieldId = params.id || params.fieldId
    const index = datasetFields.findIndex((field) => String(field.id) === String(fieldId))
    if (index < 0) return fail(404, '字段不存在')
    datasetFields.splice(index, 1)
    return ok(null, '字段已删除')
  }
  if (path === '/warehouse/dataset/refs' && method === 'POST') {
    const target = findById(datasets, params.id)
    if (!target) return fail(404, '数据集不存在')
    const panelIds = panelCharts.filter((chart) => String(chart.tableId) === String(target.id)).map((chart) => String(chart.panelId))
    const refPanels = panels.filter((panel) => panelIds.includes(String(panel.id))).map((panel) => ({ id: panel.id, name: panel.name, owner: panel.owner }))
    return ok({ panels: refPanels, templates: [], total: refPanels.length })
  }
  if (path === '/warehouse/dataset/syncToDoris' && method === 'POST') {
    const target = findById(datasets, params.id)
    if (!target) return fail(404, '数据集不存在')
    target.dorisSync = 1
    target.dorisTable = 'doris_' + target.id
    target.updateTime = nowText()
    return ok({ datasetId: target.id, dorisTable: target.dorisTable, status: 'SUCCESS' }, '已同步到 Doris')
  }

  /* ---------------- 数据仓库：同步任务 ---------------- */

  if (path === '/warehouse/sync/list' && method === 'GET') {
    const filtered = syncTasks.filter((task) => match(task.name + ' ' + task.sourceTable + ' ' + task.targetTable, params.keyword) && (!params.status || task.status === params.status))
    return ok(paginate(filtered.map(syncTaskView), params))
  }
  if (path === '/warehouse/sync/page') {
    const filtered = syncTasks.filter((task) => match(task.name + ' ' + task.sourceTable + ' ' + task.targetTable, params.keyword) && (!params.status || task.status === params.status))
    return ok(paginate(filtered, params))
  }
  if (path === '/warehouse/sync/detail' && method === 'POST') {
    const target = findById(syncTasks, params.id)
    return target ? ok(syncTaskView(target)) : fail(404, '同步任务不存在')
  }
  if ((path === '/warehouse/sync/create' || path === '/warehouse/sync/add') && method === 'POST') {
    if (!params.name) return fail(400, '任务名称不能为空')
    if (!params.sourceTable) return fail(400, '源表不能为空')
    if (!params.targetTable) return fail(400, '目标表不能为空')
    const datasource = findById(datasources, params.sourceDatasourceId)
    const item = {
      id: uid(),
      name: params.name,
      sourceDatasourceId: params.sourceDatasourceId ? String(params.sourceDatasourceId) : '3001',
      sourceDatasourceName: datasource ? datasource.name : '主业务库',
      sourceTable: params.sourceTable,
      targetTable: params.targetTable,
      syncMode: params.syncMode || 'INCREMENTAL',
      cronExpression: params.cronExpression || '0 */10 * * * ?',
      status: 'PENDING',
      lastSyncTime: '',
      syncCount: 0,
      errorMessage: '',
      createTime: nowText()
    }
    syncTasks.unshift(item)
    return ok(item.id, '创建成功')
  }
  if ((path === '/warehouse/sync/update' || path === '/warehouse/sync/edit') && method === 'POST') {
    const target = findById(syncTasks, params.id)
    if (!target) return fail(404, '同步任务不存在')
    Object.assign(target, params, { id: target.id })
    return ok(null, '更新成功')
  }
  if ((path === '/warehouse/sync/start' || path === '/warehouse/sync/restart') && method === 'POST') {
    const target = findById(syncTasks, params.id)
    if (!target) return fail(404, '同步任务不存在')
    target.status = 'RUNNING'
    target.lastSyncTime = nowText()
    return ok(null, '任务已启动')
  }
  if (path === '/warehouse/sync/stop' && method === 'POST') {
    const target = findById(syncTasks, params.id)
    if (!target) return fail(404, '同步任务不存在')
    target.status = 'STOPPED'
    return ok(null, '任务已停止')
  }
  if (path === '/warehouse/sync/delete' && method === 'POST') {
    const index = syncTasks.findIndex((task) => String(task.id) === String(params.id))
    if (index < 0) return fail(404, '同步任务不存在')
    syncTasks.splice(index, 1)
    return ok(null, '删除成功')
  }
  if (path === '/warehouse/sync/restart-all-cdc' && method === 'POST') {
    const batchId = uid()
    const batch = { batchId, total: syncTasks.length, success: 0, fail: 0, status: 'RUNNING', startTime: nowText(), endTime: '' }
    cdcBatches.set(batchId, batch)
    syncTasks.forEach((task) => {
      task.status = 'RUNNING'
    })
    return ok(batch, '批量重启已提交')
  }
  if (path === '/warehouse/sync/restart-all-cdc/status' && method === 'POST') {
    const batch = cdcBatches.get(String(params.batchId))
    if (!batch) return fail(404, '批次不存在')
    if (batch.status === 'RUNNING') {
      batch.success = batch.total
      batch.status = 'SUCCESS'
      batch.endTime = nowText()
    }
    return ok(batch)
  }
  if (path === '/warehouse/sync/status' && method === 'POST') {
    const target = findById(syncTasks, params.id)
    if (!target) return fail(404, '同步任务不存在')
    return ok({ id: target.id, status: target.status, progress: target.status === 'RUNNING' ? 62 : 100, lastRows: target.lastRows || 0, errorMessage: target.errorMessage || '', lastSyncTime: target.lastSyncTime || '' })
  }

  /* ---------------- 数据仓库：物化表 ---------------- */

  if (path === '/warehouse/materialized/page') {
    const filtered = materializedTables.filter((table) => match(table.name + ' ' + table.datasetName, params.keyword))
    return ok(paginate(filtered, params))
  }
  if (path === '/warehouse/materialized/refresh-all' && method === 'POST') {
    materializedTables.forEach((table) => {
      table.status = 'RUNNING'
    })
    return ok({ batchId: uid(), message: '全量刷新任务已提交', submittedAt: nowText() })
  }
  if (path === '/warehouse/materialized/refresh' && method === 'POST') {
    const tableName = params.tableName || params.name
    const target = tableName ? materializedTables.find((table) => table.name === tableName) : findById(materializedTables, params.id)
    if (!target) return fail(404, '物化表不存在')
    target.status = 'RUNNING'
    return ok({ tableName: target.name, status: 'RUNNING', message: '刷新任务已提交' })
  }
  if (path === '/warehouse/materialized/config/list' && method === 'GET') {
    return ok(materializedConfigs)
  }
  if (path === '/warehouse/materialized/config/detail' && method === 'POST') {
    const target = findById(materializedConfigs, params.id)
    return target ? ok(target) : fail(404, '物化表配置不存在')
  }
  if (path === '/warehouse/materialized/config/add' && method === 'POST') {
    if (!params.tableName) return fail(400, '物化表名称不能为空')
    if (materializedConfigs.some((item) => item.tableName === params.tableName)) return fail(400, '物化表配置已存在：' + params.tableName)
    const item = {
      id: uid(),
      tableName: params.tableName,
      description: params.description || '',
      refreshSql: params.refreshSql || 'REFRESH MATERIALIZED VIEW ' + params.tableName,
      sortOrder: params.sortOrder === undefined ? materializedConfigs.length + 1 : Number(params.sortOrder),
      enabled: params.enabled === undefined ? 1 : Number(params.enabled),
      refreshInterval: params.refreshInterval === undefined ? 300 : Number(params.refreshInterval),
      createTime: nowText(),
      updateTime: nowText()
    }
    materializedConfigs.push(item)
    return ok(item.id, '新增成功')
  }
  if (path === '/warehouse/materialized/config/update' && method === 'POST') {
    const target = findById(materializedConfigs, params.id)
    if (!target) return fail(404, '物化表配置不存在')
    Object.assign(target, params, { id: target.id, updateTime: nowText() })
    return ok(null, '更新成功')
  }
  if (path === '/warehouse/materialized/config/delete' && method === 'POST') {
    const index = materializedConfigs.findIndex((item) => String(item.id) === String(params.id))
    if (index < 0) return fail(404, '物化表配置不存在')
    materializedConfigs.splice(index, 1)
    return ok(null, '删除成功')
  }
  if ((path === '/warehouse/materialized/add' || path === '/warehouse/materialized/update') && method === 'POST') {
    if (!params.name && !params.tableName) return fail(400, '物化表名称不能为空')
    const item = { id: uid(), name: params.name || params.tableName, datasetName: params.datasetName || '', refreshMode: params.refreshMode || 'MANUAL', cron: params.cron || '', status: 'PENDING', lastRefreshTime: '', durationMs: 0, rowCount: 0, createTime: nowText() }
    materializedTables.push(item)
    return ok(item.id, '保存成功')
  }

  /* ---------------- 数据仓库：SeaTunnel 作业 ---------------- */

  if (path === '/warehouse/seatunnel/jobs' && method === 'GET') {
    const filtered = seatunnelJobs
      .filter((job) => {
        if (params.status && job.status !== params.status) return false
        return match(job.jobName + ' ' + job.jobId, params.keyword)
      })
      .sort((a, b) => String(b.createTime ?? '').localeCompare(String(a.createTime ?? '')))
    return ok(paginate(filtered.map(seatunnelJobView), params))
  }
  if (path === '/warehouse/seatunnel/jobs/detail' && method === 'POST') {
    const job = seatunnelJobs.find((item) => item.jobId === String(params.jobId))
    return job ? ok(seatunnelJobView(job)) : fail(404, '作业不存在')
  }
  if (path === '/warehouse/seatunnel/jobs/stop' && method === 'POST') {
    const job = seatunnelJobs.find((item) => item.jobId === String(params.jobId))
    if (!job) return fail(404, '作业不存在')
    job.status = 'CANCELED'
    job.endTime = nowText()
    job.updateTime = job.endTime
    return ok(null, '作业已停止')
  }
  if (path === '/warehouse/seatunnel/jobs/restart' && method === 'POST') {
    const job = seatunnelJobs.find((item) => item.jobId === String(params.jobId))
    if (!job) return fail(404, '作业不存在')
    const now = nowText()
    // 与后端一致：旧作业停止并确认终态 CANCELED，重启后提交新作业，回传新作业去向
    job.status = 'CANCELED'
    job.endTime = now
    job.updateTime = now
    const createTime = nextCreateTime(seatunnelJobs)
    const newJob = {
      jobId: 'st-' + uid(),
      jobName: job.jobName,
      jobType: job.jobType,
      engine: job.engine,
      status: 'RUNNING',
      parallelism: job.parallelism,
      checkpointInterval: job.checkpointInterval,
      readRowCount: 0,
      writeRowCount: 0,
      startTime: createTime,
      endTime: null,
      createTime,
      updateTime: createTime
    }
    seatunnelJobs.unshift(newJob)
    return ok({ oldJobId: job.jobId, newJobId: newJob.jobId, newJobStatus: newJob.status }, '作业已重启')
  }

  /* ---------------- 数据分析：大屏 ---------------- */

  if (path === '/bi/panel/page') {
    const filtered = panels.filter((panel) => match(panel.name + ' ' + panel.folder + ' ' + panel.owner, params.keyword))
    return ok(paginate(filtered, params))
  }
  if (path === '/bi/panel/tree' && method === 'GET') {
    const folders = []
    panels.forEach((panel) => {
      if (!folders.includes(panel.folder)) folders.push(panel.folder)
    })
    return ok(folders.map((folder, index) => ({
      id: 'folder-' + (index + 1),
      name: folder,
      pid: '0',
      level: 1,
      nodeType: 'folder',
      canEdit: true,
      children: panels
        .filter((panel) => panel.folder === folder && match(panel.name, params.keyword))
        .map(panelView)
    })).filter((node) => node.children.length > 0))
  }
  if (path === '/bi/panel/my-published' && method === 'GET') {
    return ok(panels.filter((panel) => panel.published).map(panelView))
  }
  if (path === '/bi/panel/home' && method === 'GET') {
    const home = panels.find((panel) => Number(panel.isHome) === 1) || panels.find((panel) => Number(panel.isDefault) === 1) || panels.find((panel) => panel.published)
    if (!home) return fail(404, '尚未配置首页驾驶舱')
    return ok({ ...panelView(home), homeSource: home.isHome ? 'GLOBAL' : 'DEFAULT', personalHomeId: null })
  }
  if (path === '/bi/panel/home-scope/list' && method === 'GET') {
    const list = homeScopes.filter((scope) => !params.panelId || String(scope.panelId) === String(params.panelId))
    return ok(list)
  }
  if (path === '/bi/panel/detail' && method === 'POST') {
    const target = findById(panels, params.id)
    return target ? ok(panelView(target)) : fail(404, '大屏不存在')
  }
  if (path === '/bi/panel/published' && method === 'POST') {
    const target = findById(panels, params.id)
    if (!target) return fail(404, '大屏不存在')
    if (!target.published) return fail(403, '大屏未发布或无权查看')
    return ok(panelView(target))
  }
  if (path === '/bi/panel/published/chart-data' && method === 'POST') {
    const chart = panelCharts.find((item) => String(item.id) === String(params.chartId) && String(item.panelId) === String(params.panelId))
    if (!chart) return fail(403, '图表不属于该看板或未发布')
    return ok(chartDataOf(chart))
  }
  if (path === '/bi/panel/save' && method === 'POST') {
    if (!params.name) return fail(400, '驾驶舱名称不能为空')
    const item = {
      id: uid(),
      name: params.name,
      pid: params.pid ? String(params.pid) : '0',
      folder: params.folder || '未分组',
      panelStyle: params.panelStyle || '{}',
      panelData: params.panelData || '{}',
      snapshot: params.snapshot || '',
      published: false,
      publishScope: null,
      status: 0,
      chartCount: 0,
      viewCount: 0,
      owner: params.createBy || 'Bean',
      isHome: 0,
      isDefault: 0,
      updateTime: nowText(),
      createTime: nowText()
    }
    panels.unshift(item)
    return ok({ id: item.id }, '保存成功')
  }
  if (path === '/bi/panel/update' && method === 'POST') {
    const target = findById(panels, params.id)
    if (!target) return fail(404, '大屏不存在')
    Object.assign(target, params, { id: target.id, updateTime: nowText() })
    if (Array.isArray(params.charts)) {
      for (let index = panelCharts.length - 1; index >= 0; index -= 1) {
        if (String(panelCharts[index].panelId) === String(target.id)) panelCharts.splice(index, 1)
      }
      params.charts.forEach((chart, index) => {
        panelCharts.push({ ...chart, id: chart.id ? String(chart.id) : uid(), panelId: String(target.id), sortOrder: chart.sortOrder || index + 1 })
      })
      target.chartCount = params.charts.length
    }
    return ok(null, '更新成功')
  }
  if (path === '/bi/panel/rename' && method === 'POST') {
    const target = findById(panels, params.id)
    if (!target) return fail(404, '大屏不存在')
    if (!params.name) return fail(400, '驾驶舱名称不能为空')
    target.name = params.name
    target.updateTime = nowText()
    return ok(null, '重命名成功')
  }
  if (path === '/bi/panel/set-home' && method === 'POST') {
    const target = findById(panels, params.id)
    if (!target) return fail(404, '大屏不存在')
    panels.forEach((panel) => {
      panel.isHome = 0
    })
    target.isHome = 1
    return ok(null, '已设为首页驾驶舱')
  }
  if (path === '/bi/panel/set-default' && method === 'POST') {
    const target = findById(panels, params.id)
    if (!target) return fail(404, '大屏不存在')
    panels.forEach((panel) => {
      panel.isDefault = 0
    })
    target.isDefault = 1
    return ok(null, '已设为默认驾驶舱')
  }
  if (path === '/bi/panel/unset-default' && method === 'POST') {
    const target = findById(panels, params.id)
    if (!target) return fail(404, '大屏不存在')
    target.isDefault = 0
    return ok(null, '已取消默认驾驶舱')
  }
  if (path === '/bi/panel/export-template' && method === 'POST') {
    const target = findById(panels, params.id)
    if (!target) return fail(404, '大屏不存在')
    return fileResponse('application/zip', target.name + '-模板.zip', 'PK mock panel template ' + target.id + ' ' + target.name)
  }
  if (path === '/bi/panel/delete' && method === 'POST') {
    const index = panels.findIndex((panel) => String(panel.id) === String(params.id))
    if (index < 0) return fail(404, '大屏不存在')
    const panelId = String(panels[index].id)
    panels.splice(index, 1)
    for (let i = panelCharts.length - 1; i >= 0; i -= 1) {
      if (String(panelCharts[i].panelId) === panelId) panelCharts.splice(i, 1)
    }
    for (let i = panelShares.length - 1; i >= 0; i -= 1) {
      if (String(panelShares[i].panelId) === panelId) panelShares.splice(i, 1)
    }
    for (let i = panelLinks.length - 1; i >= 0; i -= 1) {
      if (String(panelLinks[i].panelId) === panelId) panelLinks.splice(i, 1)
    }
    for (let i = homeScopes.length - 1; i >= 0; i -= 1) {
      if (String(homeScopes[i].panelId) === panelId) homeScopes.splice(i, 1)
    }
    return ok(null, '删除成功')
  }
  if (path === '/bi/panel/home-scope' && method === 'POST') {
    if (!params.panelId) return fail(400, '大屏ID不能为空')
    if (!params.scopeType) return fail(400, '范围类型不能为空')
    if (!params.scopeId) return fail(400, '范围对象不能为空')
    const panel = findById(panels, params.panelId)
    const item = {
      id: uid(),
      scopeType: params.scopeType,
      scopeId: String(params.scopeId),
      scopeName: params.scopeName || '',
      panelId: String(params.panelId),
      panelName: panel ? panel.name : '',
      createTime: nowText()
    }
    homeScopes.push(item)
    return ok(item, '首页范围已保存')
  }
  if (path === '/bi/panel/home-scope/delete' && method === 'POST') {
    const index = homeScopes.findIndex((scope) => String(scope.id) === String(params.id))
    if (index < 0) return fail(404, '首页范围不存在')
    homeScopes.splice(index, 1)
    return ok(null, '删除成功')
  }
  if (path === '/bi/panel/publish' && method === 'POST') {
    const target = findById(panels, params.id)
    if (!target) return fail(404, '大屏不存在')
    target.published = true
    target.publishScope = params.publishScope || 'ALL'
    target.publishTime = nowText()
    target.publisher = params.publisher || 'Bean'
    target.version = Number(target.version || 0) + 1
    return ok({ id: target.id, publishScope: target.publishScope, version: target.version }, '发布成功')
  }
  if (path === '/bi/panel/publish-info' && method === 'POST') {
    const target = findById(panels, params.id)
    if (!target) return fail(404, '大屏不存在')
    return ok({ panelId: target.id, published: !!target.published, publishScope: target.publishScope || null, publishTime: target.publishTime || null, publisher: target.publisher || null, version: target.version || 0 })
  }
  if (path === '/bi/panel/unpublish' && method === 'POST') {
    const target = findById(panels, params.id)
    if (!target) return fail(404, '大屏不存在')
    target.published = false
    target.publishScope = null
    return ok(null, '已取消发布')
  }
  if (path === '/bi/panel/link' && method === 'POST') {
    const target = findById(panels, params.id || params.panelId)
    if (!target) return fail(404, '大屏不存在')
    const item = {
      id: uid(),
      panelId: String(target.id),
      linkType: params.linkType || 'EXTERNAL',
      url: params.url || 'https://bi.example.com/panel/' + target.id,
      token: 'mock-link-' + Date.now(),
      expireTime: params.expireTime || nowText(),
      createBy: 'Bean',
      createTime: nowText()
    }
    panelLinks.push(item)
    return ok(item, '外链已生成')
  }
  if (path === '/bi/panel/link/query' && method === 'POST') {
    const panelId = params.panelId || params.id
    if (!panelId) return fail(400, '大屏ID不能为空')
    return ok(panelLinks.filter((link) => String(link.panelId) === String(panelId)))
  }
  if (path === '/bi/panel/view' && method === 'POST') {
    const target = findById(panels, params.id)
    if (!target) return fail(404, '大屏不存在')
    target.viewCount = Number(target.viewCount || 0) + 1
    return ok({ ...panelView(target), filters: [{ id: 'f1', name: '日期范围', field: 'dt', type: 'dateRange' }, { id: 'f2', name: '部门', field: 'dept_name', type: 'select' }] })
  }
  if (path === '/bi/panel/view/chart-data' && method === 'POST') {
    const chart = panelCharts.find((item) => String(item.id) === String(params.chartId) && String(item.panelId) === String(params.panelId))
    if (!chart) return fail(404, '图表不存在')
    return ok(chartDataOf(chart))
  }
  if (path === '/bi/panel/view/filters' && method === 'POST') {
    if (!findById(panels, params.id || params.panelId)) return fail(404, '大屏不存在')
    return ok([
      { id: 'f1', name: '日期范围', field: 'dt', type: 'dateRange', defaultValue: ['2026-11-01', '2026-11-24'] },
      { id: 'f2', name: '部门', field: 'dept_name', type: 'select', options: ['平台研发中心', '数据智能中心', '安全与运维中心'] }
    ])
  }
  if (path === '/bi/panel/share/list' && method === 'POST') {
    const panelId = params.panelId || params.id
    if (!panelId) return fail(400, '大屏ID不能为空')
    return ok(panelShares.filter((share) => String(share.panelId) === String(panelId)))
  }
  if (path === '/bi/panel/share' && method === 'POST') {
    const panel = findById(panels, params.panelId || params.id)
    if (!panel) return fail(404, '大屏不存在')
    if (!params.targetId) return fail(400, '分享对象不能为空')
    const item = {
      id: uid(),
      panelId: String(panel.id),
      shareType: params.shareType || 'USER',
      targetId: String(params.targetId),
      targetName: params.targetName || '',
      permission: params.permission || 'VIEW',
      createBy: 'Bean',
      createTime: nowText()
    }
    panelShares.push(item)
    return ok(item, '分享成功')
  }
  if (path === '/bi/panel/share/delete' && method === 'POST') {
    const index = panelShares.findIndex((share) => String(share.id) === String(params.id))
    if (index < 0) return fail(404, '分享记录不存在')
    panelShares.splice(index, 1)
    return ok(null, '已取消分享')
  }
  if (path === '/bi/panel/refs/by-dataset' && method === 'POST') {
    const datasetId = params.datasetId || params.id
    if (!datasetId) return fail(400, '数据集ID不能为空')
    const panelIds = panelCharts.filter((chart) => String(chart.tableId) === String(datasetId)).map((chart) => String(chart.panelId))
    const refPanels = panels.filter((panel) => panelIds.includes(String(panel.id))).map((panel) => ({ id: panel.id, name: panel.name, owner: panel.owner }))
    return ok({ panels: refPanels, total: refPanels.length })
  }

  /* ---------------- 数据分析：模板 ---------------- */

  if (path === '/bi/template/list' && method === 'GET') {
    const filtered = templates.filter((template) => match(template.name + ' ' + template.category, params.keyword) && (!params.category || template.category === params.category))
    return ok(filtered)
  }
  if (path === '/bi/template/page') {
    const filtered = templates.filter((template) => match(template.name + ' ' + template.category, params.keyword))
    return ok(paginate(filtered, params))
  }
  if (path === '/bi/template/detail' && method === 'POST') {
    const target = findById(templates, params.id)
    return target ? ok(target) : fail(404, '模板不存在')
  }
  if (path === '/bi/template/save' && method === 'POST') {
    if (!params.name) return fail(400, '模板名称不能为空')
    const target = params.id ? findById(templates, params.id) : null
    if (target) {
      Object.assign(target, params, { id: target.id, updateTime: nowText() })
      return ok(target, '保存成功')
    }
    const item = {
      id: uid(),
      name: params.name,
      category: params.category || '',
      templateType: params.templateType || 'panel',
      panelStyle: params.panelStyle || '{}',
      panelData: params.panelData || '{}',
      charts: params.charts || '[]',
      snapshot: params.snapshot || '',
      chartCount: 0,
      usageCount: 0,
      status: 1,
      owner: params.createBy || 'Bean',
      updateTime: nowText(),
      createTime: nowText()
    }
    templates.unshift(item)
    return ok(item, '保存成功')
  }
  if (path === '/bi/template/import' && method === 'POST') {
    const item = {
      id: uid(),
      name: '导入模板-' + Date.now(),
      category: params.category || '',
      templateType: 'panel',
      charts: '[]',
      chartCount: 0,
      usageCount: 0,
      status: 1,
      owner: 'Bean',
      updateTime: nowText(),
      createTime: nowText()
    }
    templates.unshift(item)
    return ok(item, '模板导入成功')
  }
  if (path === '/bi/template/use' && method === 'POST') {
    const templateId = params.templateId || params.id
    const template = findById(templates, templateId)
    if (!template) return fail(404, '模板不存在')
    const item = {
      id: uid(),
      name: params.panelName || template.name + '-副本',
      folder: template.category || '未分组',
      published: false,
      status: 0,
      chartCount: template.chartCount || 0,
      viewCount: 0,
      owner: 'Bean',
      isHome: 0,
      isDefault: 0,
      updateTime: nowText(),
      createTime: nowText()
    }
    panels.unshift(item)
    template.usageCount = Number(template.usageCount || 0) + 1
    templateUsages.push({ id: uid(), templateId: String(template.id), templateName: template.name, panelId: String(item.id), panelName: item.name, createBy: 'Bean', createTime: nowText() })
    return ok(panelView(item), '已使用模板创建驾驶舱')
  }
  if (path === '/bi/template/usages' && method === 'POST') {
    const templateId = params.id || params.templateId
    if (!templateId) return fail(400, '模板ID不能为空')
    return ok(templateUsages.filter((usage) => String(usage.templateId) === String(templateId)))
  }
  if (path === '/bi/template/delete' && method === 'POST') {
    const index = templates.findIndex((template) => String(template.id) === String(params.id))
    if (index < 0) return fail(404, '模板不存在')
    templates.splice(index, 1)
    for (let i = templateUsages.length - 1; i >= 0; i -= 1) {
      if (String(templateUsages[i].templateId) === String(params.id)) templateUsages.splice(i, 1)
    }
    return ok(null, '删除成功')
  }
  if (path === '/bi/template/apply' && method === 'POST') {
    const template = findById(templates, params.templateId)
    if (!template) return fail(404, '模板不存在')
    const panel = findById(panels, params.panelId)
    if (!panel) return fail(404, '大屏不存在')
    panel.panelStyle = template.panelStyle || panel.panelStyle
    panel.panelData = template.panelData || panel.panelData
    panel.updateTime = nowText()
    return ok(null, '模板已应用到驾驶舱')
  }

  /* ---------------- 智能监控：规则 ---------------- */

  if (path === '/monitor/rule/page' && method === 'POST') {
    const filtered = monitorRules.filter((rule) => {
      const keywordHit = match(rule.name + ' ' + rule.description, params.keyword)
      const enabledHit = params.enabled === undefined || params.enabled === '' || Number(rule.enabled) === Number(params.enabled)
      const levelHit = !params.alertLevel || rule.alertLevel === params.alertLevel
      return keywordHit && enabledHit && levelHit
    })
    return ok(paginate(filtered, params))
  }
  if (path === '/monitor/rule/detail' && method === 'POST') {
    const target = findById(monitorRules, params.id)
    if (!target) return fail(404, '监控规则不存在')
    const channels = monitorChannels.filter((channel) => (target.channelIds || []).map(String).includes(String(channel.id)))
    return ok({ ...target, channels, channelNames: channels.map((channel) => channel.name) })
  }
  if (path === '/monitor/rule' && method === 'POST') {
    if (!params.name) return fail(400, '规则名称不能为空')
    if (!params.cronExpression && !params.frequencyType) return fail(400, '执行频率不能为空')
    const item = {
      id: uid(),
      name: params.name,
      description: params.description || '',
      cronExpression: params.cronExpression || '0 */5 * * * ?',
      frequencyType: params.frequencyType || 'preset',
      alertMethods: params.alertMethods || ['SITE'],
      alertLevel: params.alertLevel || 'WARNING',
      alertType: params.alertType || 'DATASET',
      datasetId: params.datasetId || null,
      datasetName: params.datasetName || null,
      channelIds: idsOf(params.channelIds),
      channelNames: params.channelNames || [],
      notificationLimit: params.notificationLimit === undefined ? 5 : Number(params.notificationLimit),
      notifiedCount: 0,
      enabled: params.enabled === undefined ? 1 : Number(params.enabled),
      lastExecuteTime: '',
      createTime: nowText(),
      metrics: params.metrics || []
    }
    monitorRules.unshift(item)
    return ok(item, '创建成功')
  }
  if (path === '/monitor/rule/update' && method === 'POST') {
    const target = findById(monitorRules, params.id)
    if (!target) return fail(404, '监控规则不存在')
    const next = { ...params, id: target.id }
    if (params.channelIds !== undefined) next.channelIds = idsOf(params.channelIds)
    Object.assign(target, next)
    return ok(target, '更新成功')
  }
  if (path === '/monitor/rule/delete' && method === 'POST') {
    const index = monitorRules.findIndex((rule) => String(rule.id) === String(params.id))
    if (index < 0) return fail(404, '监控规则不存在')
    monitorRules.splice(index, 1)
    return ok(null, '删除成功')
  }
  if (path === '/monitor/rule/execute' && method === 'POST') {
    const rule = findById(monitorRules, params.id)
    if (!rule) return fail(404, '监控规则不存在')
    rule.lastExecuteTime = nowText()
    rule.notifiedCount = Number(rule.notifiedCount || 0) + 1
    const channel = monitorChannels.find((item) => (rule.channelIds || []).map(String).includes(String(item.id))) || monitorChannels[0]
    const event = {
      id: uid(),
      ruleId: String(rule.id),
      ruleName: rule.name,
      channelId: channel ? String(channel.id) : '',
      channelName: channel ? channel.name : '',
      recipient: 'Bean',
      content: '【' + (rule.alertLevel || 'WARNING') + '】' + rule.name + ' 手动执行触发',
      alertLevel: rule.alertLevel || 'WARNING',
      status: 'SENT',
      errorMessage: null,
      read: 0,
      traceId: 'tr-' + Date.now().toString(16),
      createTime: nowText()
    }
    alertEvents.unshift(event)
    return ok({ eventId: event.id, notifiedCount: rule.notifiedCount }, '已触发执行')
  }
  if (path === '/monitor/rule/toggle' && method === 'POST') {
    const rule = findById(monitorRules, params.id)
    if (!rule) return fail(404, '监控规则不存在')
    rule.enabled = params.enabled ? 1 : 0
    return ok({ id: rule.id, enabled: rule.enabled }, rule.enabled ? '已启用' : '已停用')
  }
  if (path === '/monitor/rule/reset-notification-count' && method === 'POST') {
    const rule = findById(monitorRules, params.id)
    if (!rule) return fail(404, '监控规则不存在')
    rule.notifiedCount = 0
    return ok({ id: rule.id, notifiedCount: 0 }, '通知次数已重置')
  }

  /* ---------------- 智能监控：通知渠道 ---------------- */

  if (path === '/monitor/channel/page' && method === 'POST') {
    const filtered = monitorChannels.filter((channel) => match(channel.name + ' ' + channel.type, params.keyword) && (params.enabled === undefined || params.enabled === '' || Number(channel.enabled) === Number(params.enabled)))
    return ok(paginate(filtered, params))
  }
  if (path === '/monitor/channel/detail' && method === 'POST') {
    const target = findById(monitorChannels, params.id)
    return target ? ok(target) : fail(404, '通知渠道不存在')
  }
  if (path === '/monitor/channel' && method === 'POST') {
    if (!params.name) return fail(400, '渠道名称不能为空')
    if (!params.type) return fail(400, '渠道类型不能为空')
    const item = {
      id: uid(),
      name: params.name,
      type: params.type,
      targetUserIds: idsOf(params.targetUserIds),
      targetUserNames: params.targetUserNames || '',
      phoneNumber: params.phoneNumber || null,
      emails: params.emails || null,
      webhookUrl: params.webhookUrl || null,
      enabled: params.enabled === undefined ? 1 : Number(params.enabled),
      createTime: nowText()
    }
    monitorChannels.unshift(item)
    return ok(item, '创建成功')
  }
  if (path === '/monitor/channel/update' && method === 'POST') {
    const target = findById(monitorChannels, params.id)
    if (!target) return fail(404, '通知渠道不存在')
    const next = { ...params, id: target.id }
    if (params.targetUserIds !== undefined) next.targetUserIds = idsOf(params.targetUserIds)
    Object.assign(target, next)
    return ok(target, '更新成功')
  }
  if (path === '/monitor/channel/delete' && method === 'POST') {
    const channel = findById(monitorChannels, params.id)
    if (!channel) return fail(404, '通知渠道不存在')
    const referenced = monitorRules.some((rule) => (rule.channelIds || []).map(String).includes(String(channel.id)))
    if (referenced) return fail(400, '通知渠道正在被监控规则引用，无法删除')
    monitorChannels.splice(monitorChannels.indexOf(channel), 1)
    return ok(null, '删除成功')
  }
  if (path === '/monitor/channel/test' && method === 'POST') {
    const channel = findById(monitorChannels, params.id)
    if (!channel) return fail(404, '通知渠道不存在')
    if (Number(channel.enabled) === 0) return fail(400, '渠道已停用，请先启用')
    return ok({ success: true, channelId: channel.id, message: '测试消息已发送', sentAt: nowText() })
  }
  if (path === '/monitor/channel/toggle' && method === 'POST') {
    const channel = findById(monitorChannels, params.id)
    if (!channel) return fail(404, '通知渠道不存在')
    channel.enabled = params.enabled ? 1 : 0
    return ok({ id: channel.id, enabled: channel.enabled }, channel.enabled ? '已启用' : '已停用')
  }

  /* ---------------- 智能监控：告警事件 / 历史 / 日志 ---------------- */

  if (path === '/monitor/alert-event/page') {
    const filtered = alertEvents.filter((event) => {
      const keywordHit = match(event.ruleName + ' ' + event.recipient + ' ' + event.content, params.keyword)
      const statusHit = !params.status || event.status === params.status
      const levelHit = !params.alertLevel || event.alertLevel === params.alertLevel
      const readHit = params.read === undefined || params.read === '' || Number(event.read) === Number(params.read)
      return keywordHit && statusHit && levelHit && readHit
    })
    return ok(paginate(filtered, params))
  }
  if (path === '/monitor/alert-event/unread' && method === 'GET') {
    const limit = Math.max(Number(params.limit || 20), 1)
    return ok(alertEvents.filter((event) => Number(event.read) === 0).slice(0, limit))
  }
  if (path === '/monitor/alert-event/detail' && method === 'POST') {
    const target = findById(alertEvents, params.id)
    return target ? ok(target) : fail(404, '告警事件不存在')
  }
  if (path === '/monitor/alert-event/delete' && method === 'POST') {
    const index = alertEvents.findIndex((event) => String(event.id) === String(params.id))
    if (index < 0) return fail(404, '告警事件不存在')
    alertEvents.splice(index, 1)
    return ok(null, '删除成功')
  }
  if (path === '/monitor/alert-event/batch-delete' && method === 'POST') {
    const ids = Array.isArray(params) ? params.map(String) : idsOf(params.ids)
    for (let index = alertEvents.length - 1; index >= 0; index -= 1) {
      if (ids.includes(String(alertEvents[index].id))) alertEvents.splice(index, 1)
    }
    return ok({ deleted: ids.length }, '批量删除成功')
  }
  if (path === '/monitor/alert-event/export' && method === 'POST') {
    return csvResponse('告警事件-' + Date.now() + '.csv', ['事件ID', '规则', '渠道', '接收人', '级别', '状态', '触发时间'], alertEvents.map((event) => [event.id, event.ruleName, event.channelName, event.recipient, event.alertLevel, event.status, event.createTime]))
  }
  if (path === '/monitor/alert-event/read' && method === 'POST') {
    const target = findById(alertEvents, params.id)
    if (!target) return fail(404, '告警事件不存在')
    target.read = 1
    return ok(null, '已标记为已读')
  }
  if (path === '/monitor/alert-event/read-all' && method === 'POST') {
    alertEvents.forEach((event) => {
      event.read = 1
    })
    return ok(null, '全部已读')
  }
  if (path === '/monitor/history/page' && method === 'POST') {
    const filtered = notifyHistory.filter((history) => match(history.ruleName + ' ' + history.recipient, params.keyword) && (!params.sendStatus || history.sendStatus === params.sendStatus))
    return ok(paginate(filtered, params))
  }
  if (path === '/monitor/history/detail' && method === 'POST') {
    const target = findById(notifyHistory, params.id)
    return target ? ok(target) : fail(404, '通知记录不存在')
  }
  if (path === '/monitor/log/page' && method === 'POST') {
    const filtered = monitorLogs.filter((log) => match(log.module + ' ' + log.message, params.keyword) && (!params.level || log.level === params.level))
    return ok(paginate(filtered, params))
  }

  return null
}

export function mockApiPlugin() {
  return {
    name: 'ai-demo-mock-api',
    configureServer(server) {
      server.middlewares.use(async (req, res, next) => {
        if (!req.url?.startsWith('/api/')) return next()
        const url = new URL(req.url, 'http://localhost')
        const path = url.pathname.replace(/^\/api/, '')
        const query = Object.fromEntries(url.searchParams)
        const contentType = String(req.headers['content-type'] || '')
        let body = { ...query }
        let raw = ''
        if (req.method !== 'GET' && req.method !== 'HEAD') {
          raw = await readRaw(req)
          if (contentType.includes('application/json')) {
            try {
              const parsed = raw ? JSON.parse(raw) : {}
              body = Array.isArray(parsed) ? parsed : { ...query, ...parsed }
            } catch {
              body = { ...query }
            }
          }
        }
        const result = await handle(path, req.method, body, { query, raw, contentType, headers: req.headers })
        if (result && result.__file) {
          res.statusCode = 200
          res.setHeader('Content-Type', result.contentType)
          res.setHeader('Content-Disposition', 'attachment; filename*=UTF-8\'\'' + encodeURIComponent(result.fileName))
          res.setHeader('Cache-Control', 'no-store')
          res.end(result.content)
          return
        }
        res.setHeader('Content-Type', 'application/json; charset=utf-8')
        res.setHeader('Cache-Control', 'no-store')
        res.statusCode = 200
        res.end(JSON.stringify(result))
      })
    }
  }
}
