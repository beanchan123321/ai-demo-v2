#!/usr/bin/env node
/**
 * Mock 覆盖率自检：逐个调用任务清单里的端点，校验 HTTP 200 且 code 符合预期，
 * 并通过真实写操作验证内存数据变化（新增可见、删除消失、启停生效）。
 *
 * 运行：cd web; node e2e/mock-coverage.mjs
 * 前置：shell dev server 已启动（默认 http://localhost:3000，mock 挂在 /api）
 */

const BASE = process.env.MOCK_BASE || 'http://localhost:3000/api'
const RUN = 'mock' + Date.now().toString(36)

const REQUIRED = [
  // ADMIN
  'POST /admin/menu', 'POST /admin/menu/update', 'POST /admin/menu/delete', 'POST /admin/menu/detail',
  'POST /admin/dept', 'POST /admin/dept/update', 'POST /admin/dept/delete', 'POST /admin/dept/detail', 'POST /admin/dept/import',
  'GET /admin/dept/import/template',
  'POST /admin/permission', 'POST /admin/permission/update', 'POST /admin/permission/delete', 'POST /admin/permission/detail',
  'POST /admin/permission/menu', 'POST /admin/permission/page',
  'POST /admin/role', 'POST /admin/role/update', 'POST /admin/role/delete', 'POST /admin/role/menus',
  'POST /admin/role/menus/query', 'POST /admin/role/permissions', 'POST /admin/role/permissions/query',
  'POST /admin/role/users', 'POST /admin/role/users/query', 'POST /admin/role/baseDetail',
  'POST /admin/user', 'POST /admin/user/update', 'POST /admin/user/delete', 'POST /admin/user/batch-delete',
  'POST /admin/user/export', 'POST /admin/user/status', 'POST /admin/user/reset-password',
  'GET /admin/user/import/template', 'POST /admin/user/import',
  'POST /admin/config/logo', 'GET /admin/config/public',
  // WAREHOUSE datasource
  'GET /warehouse/datasource/list', 'POST /warehouse/datasource/base', 'POST /warehouse/datasource/detail',
  'POST /warehouse/datasource/copy', 'POST /warehouse/datasource/add', 'POST /warehouse/datasource/update',
  'POST /warehouse/datasource/delete', 'POST /warehouse/datasource/validate', 'POST /warehouse/datasource/validate/saved',
  'POST /warehouse/datasource/api-test-all', 'POST /warehouse/datasource/api-structure', 'POST /warehouse/datasource/api-refresh',
  'POST /warehouse/datasource/tables', 'POST /warehouse/datasource/tableFields', 'POST /warehouse/datasource/import-excel',
  'GET /warehouse/datasource/import-template', 'GET /warehouse/datasource/types',
  // WAREHOUSE dataset
  'POST /warehouse/dataset/list', 'POST /warehouse/dataset/detail', 'POST /warehouse/dataset/listByGroup',
  'POST /warehouse/dataset/save', 'POST /warehouse/dataset/update', 'POST /warehouse/dataset/delete',
  'POST /warehouse/dataset/preview', 'POST /warehouse/dataset/export', 'POST /warehouse/dataset/fields',
  'POST /warehouse/dataset/fields/copy', 'POST /warehouse/dataset/fields/calc/save',
  'POST /warehouse/dataset/fields/calc/validate', 'POST /warehouse/dataset/fields/batchEdit',
  'POST /warehouse/dataset/fields/delete', 'POST /warehouse/dataset/refs', 'POST /warehouse/dataset/syncToDoris',
  'GET /warehouse/dataset/group/tree', 'POST /warehouse/dataset/group/save', 'POST /warehouse/dataset/group/update',
  'POST /warehouse/dataset/group/delete',
  // WAREHOUSE sync
  'GET /warehouse/sync/list', 'POST /warehouse/sync/detail', 'POST /warehouse/sync/create', 'POST /warehouse/sync/update',
  'POST /warehouse/sync/start', 'POST /warehouse/sync/stop', 'POST /warehouse/sync/delete',
  'POST /warehouse/sync/restart-all-cdc', 'POST /warehouse/sync/restart-all-cdc/status', 'POST /warehouse/sync/status',
  // WAREHOUSE materialized
  'POST /warehouse/materialized/refresh-all', 'POST /warehouse/materialized/refresh',
  'POST /warehouse/materialized/config/detail', 'POST /warehouse/materialized/config/add',
  'POST /warehouse/materialized/config/update', 'POST /warehouse/materialized/config/delete',
  'GET /warehouse/materialized/config/list',
  // WAREHOUSE seatunnel
  'GET /warehouse/seatunnel/jobs', 'POST /warehouse/seatunnel/jobs/detail',
  'POST /warehouse/seatunnel/jobs/stop', 'POST /warehouse/seatunnel/jobs/restart',
  // BI panel
  'GET /bi/panel/tree', 'GET /bi/panel/my-published', 'GET /bi/panel/home', 'GET /bi/panel/home-scope/list',
  'POST /bi/panel/detail', 'POST /bi/panel/published', 'POST /bi/panel/published/chart-data',
  'POST /bi/panel/save', 'POST /bi/panel/update', 'POST /bi/panel/rename', 'POST /bi/panel/set-home',
  'POST /bi/panel/set-default', 'POST /bi/panel/unset-default', 'POST /bi/panel/export-template',
  'POST /bi/panel/delete', 'POST /bi/panel/home-scope', 'POST /bi/panel/home-scope/delete',
  'POST /bi/panel/publish', 'POST /bi/panel/publish-info', 'POST /bi/panel/unpublish',
  'POST /bi/panel/link', 'POST /bi/panel/link/query', 'POST /bi/panel/view', 'POST /bi/panel/view/chart-data',
  'POST /bi/panel/view/filters', 'POST /bi/panel/share/list', 'POST /bi/panel/share',
  'POST /bi/panel/share/delete', 'POST /bi/panel/refs/by-dataset',
  // BI template
  'GET /bi/template/list', 'POST /bi/template/detail', 'POST /bi/template/save', 'POST /bi/template/import',
  'POST /bi/template/use', 'POST /bi/template/usages', 'POST /bi/template/delete', 'POST /bi/template/apply',
  // MONITOR
  'POST /monitor/rule/page', 'POST /monitor/rule/detail', 'POST /monitor/rule/update',
  'POST /monitor/rule/delete', 'POST /monitor/rule/execute', 'POST /monitor/rule/toggle',
  'POST /monitor/rule/reset-notification-count',
  'POST /monitor/channel/page', 'POST /monitor/channel/detail', 'POST /monitor/channel/update',
  'POST /monitor/channel/delete', 'POST /monitor/channel/test', 'POST /monitor/channel/toggle',
  'GET /monitor/alert-event/page', 'GET /monitor/alert-event/unread', 'POST /monitor/alert-event/detail',
  'POST /monitor/alert-event/delete', 'POST /monitor/alert-event/batch-delete', 'POST /monitor/alert-event/export',
  'POST /monitor/alert-event/read', 'POST /monitor/alert-event/read-all',
  'POST /monitor/history/page', 'POST /monitor/history/detail', 'POST /monitor/log/page'
]

const covered = new Set()
const failures = []
const notes = []
let callCount = 0
let assertionCount = 0

function expectTrue(condition, message) {
  assertionCount += 1
  if (!condition) failures.push('[断言] ' + message)
}

async function request(method, path, options) {
  const opts = options || {}
  const label = method + ' ' + path
  const url = new URL(BASE + path)
  const body = opts.body
  if (method === 'GET' && body) {
    Object.entries(body).forEach(([key, value]) => {
      if (value !== undefined && value !== null) url.searchParams.set(key, String(value))
    })
  }
  const headers = { Authorization: 'Bearer mock-jwt-token' }
  const init = { method, headers }
  if (opts.form) {
    init.body = opts.form
  } else if (body !== undefined && method !== 'GET') {
    headers['Content-Type'] = 'application/json'
    init.body = JSON.stringify(body)
  }

  let response
  try {
    response = await fetch(url, init)
  } catch (error) {
    failures.push(label + ' -> 连接失败：' + error.message)
    return null
  }
  callCount += 1
  covered.add(label)
  assertionCount += 1

  if (response.status !== 200) {
    failures.push(label + ' -> HTTP ' + response.status + '（期望 200）')
    return null
  }
  if (opts.file) {
    const buffer = await response.arrayBuffer()
    const contentType = response.headers.get('content-type') || ''
    if (!buffer.byteLength) failures.push(label + ' -> 文件响应为空')
    else if (!/csv|zip|octet-stream|excel/.test(contentType)) failures.push(label + ' -> 非文件响应：' + contentType)
    else notes.push('FILE ' + label + ' (' + contentType.split(';')[0] + ', ' + buffer.byteLength + 'B)')
    return { file: true }
  }

  let payload
  try {
    payload = await response.json()
  } catch (error) {
    failures.push(label + ' -> 非 JSON 响应：' + error.message)
    return null
  }
  const expected = opts.expect === undefined ? 200 : opts.expect
  if (payload.code !== expected) {
    failures.push(label + ' -> code=' + payload.code + ' message=' + payload.message + '（期望 ' + expected + '）')
    return null
  }
  return payload.data
}

const get = (path, options) => request('GET', path, options)
const post = (path, body, options) => request('POST', path, Object.assign({ body }, options))
const upload = (path) => {
  const form = new FormData()
  form.append('file', new Blob(['mock-file-content'], { type: 'application/octet-stream' }), 'mock.csv')
  return request('POST', path, { form })
}

function section(title) {
  notes.push('')
  notes.push('== ' + title + ' ==')
}

async function run() {
  section('连通性')
  const login = await post('/admin/user/login', { username: 'admin', password: 'Admin@123' })
  expectTrue(login && login.token, '登录应返回 token')

  section('ADMIN 菜单 / 部门 / 权限 / 角色')
  await post('/admin/menu/detail', { id: '101' })
  const menuName = 'Mock 自检菜单-' + RUN
  const menuId = await post('/admin/menu', { menuName, parentId: '100', menuType: 1, path: '/system/mock-check' })
  expectTrue(!!menuId, '新增菜单应返回 id')
  const menuTree = await get('/admin/menu/tree')
  expectTrue(JSON.stringify(menuTree || []).includes(menuName), '菜单树应包含新增菜单')
  await post('/admin/menu/update', { id: menuId, menuName: menuName + '（改）' })
  const menuDetail = await post('/admin/menu/detail', { id: menuId })
  expectTrue(menuDetail && menuDetail.menuName === menuName + '（改）', '菜单更新后详情应生效')
  await post('/admin/menu/delete', { id: menuId })
  await post('/admin/menu/detail', { id: menuId }, { expect: 404 })
  await post('/admin/menu', {}, { expect: 400 })

  await post('/admin/dept/detail', { id: '2' })
  const deptName = 'Mock 自检部门-' + RUN
  const deptId = await post('/admin/dept', { name: deptName, parentId: '1', leader: 'Bean' })
  expectTrue(!!deptId, '新增部门应返回 id')
  await post('/admin/dept/update', { id: deptId, name: deptName + '（改）', parentId: '1' })
  const deptDetail = await post('/admin/dept/detail', { id: deptId })
  expectTrue(deptDetail && deptDetail.deptName === deptName + '（改）', '部门更新后详情应生效')
  await upload('/admin/dept/import')
  await get('/admin/dept/import/template', { file: true })
  const deptList = await get('/admin/dept/list')
  expectTrue(JSON.stringify(deptList || []).includes('批量导入部门'), '部门导入后列表应出现导入部门')
  await post('/admin/dept/delete', { id: deptId })
  await post('/admin/dept/detail', { id: deptId }, { expect: 404 })
  await post('/admin/dept/delete', { id: '1' }, { expect: 400 })

  await post('/admin/permission/page', { pageNum: 1, pageSize: 10 })
  await post('/admin/permission/menu', { menuId: '101' })
  const permCode = 'mock:check:' + RUN
  const permId = await post('/admin/permission', { menuId: '101', permName: 'Mock 自检权限', permCode, permType: 1 })
  expectTrue(!!permId, '新增权限应返回 id')
  await post('/admin/permission/detail', { id: permId })
  await post('/admin/permission/update', { id: permId, permName: 'Mock 自检权限（改）', permCode, permType: 1, menuId: '101' })
  const permPage = await post('/admin/permission/page', { pageNum: 1, pageSize: 100, keyword: permCode })
  expectTrue(permPage && permPage.records.some((item) => item.permCode === permCode), '权限分页应能查到新增权限')
  await post('/admin/permission/delete', { id: permId })
  await post('/admin/permission', { permName: '缺少编码' }, { expect: 400 })

  await post('/admin/role/baseDetail', { id: '2' })
  const roleCode = 'MOCK_' + RUN.toUpperCase()
  const roleId = await post('/admin/role', { roleName: 'Mock 自检角色', roleCode, description: '自检' })
  expectTrue(!!roleId, '新增角色应返回 id')
  await post('/admin/role/menus', { roleId, menuIds: ['100', '101'] })
  const roleMenus = await post('/admin/role/menus/query', { roleId })
  expectTrue(Array.isArray(roleMenus) && roleMenus.includes('101'), '角色菜单授权应可回读')
  await post('/admin/role/permissions', { roleId, permissionIds: ['1001', '1002'] })
  const rolePerms = await post('/admin/role/permissions/query', { roleId })
  expectTrue(Array.isArray(rolePerms) && rolePerms.includes('1002'), '角色权限授权应可回读')
  await post('/admin/role/users', { roleId, userIds: ['10002'] })
  const roleUsers = await post('/admin/role/users/query', { roleId })
  expectTrue(Array.isArray(roleUsers) && roleUsers.map(String).includes('10002'), '角色用户授权应可回读')
  await post('/admin/role/update', { id: roleId, roleName: 'Mock 自检角色（改）', roleCode })
  const roleDetail = await post('/admin/role/baseDetail', { id: roleId })
  expectTrue(roleDetail && roleDetail.roleName === 'Mock 自检角色（改）', '角色更新后详情应生效')
  await post('/admin/role/delete', { id: roleId })
  await post('/admin/role/baseDetail', { id: roleId }, { expect: 404 })
  await post('/admin/role/delete', { id: '1' }, { expect: 403 })

  section('ADMIN 用户 / 配置')
  await post('/admin/user/page', { pageNum: 1, pageSize: 10 })
  const username = 'mock_user_' + RUN
  const userId = await post('/admin/user', { username, password: 'Mock@1234', realName: '自检用户', departmentId: '2', roleIds: '3' })
  expectTrue(!!userId, '新增用户应返回 id')
  const userPage = await post('/admin/user/page', { pageNum: 1, pageSize: 10, keyword: username })
  expectTrue(userPage && userPage.records.some((user) => user.username === username), '用户分页应能查到新增用户')
  await post('/admin/user/update', { id: userId, realName: '自检用户（改）', departmentId: '2' })
  await post('/admin/user/status', { id: userId, status: 0 })
  const disabled = await post('/admin/user/detail', { id: userId })
  expectTrue(disabled && Number(disabled.status) === 0, '停用后用户状态应为 0')
  await post('/admin/user/status', { id: userId, status: 1 })
  await post('/admin/user/reset-password', { id: userId, newPassword: 'Mock@5678' })
  await post('/admin/user/export', { ids: [userId] })
  await get('/admin/user/import/template', { file: true })
  await upload('/admin/user/import')
  await post('/admin/user/delete', { id: userId })
  await post('/admin/user/detail', { id: userId }, { expect: 404 })
  const batchA = await post('/admin/user', { username: 'mock_batch_a_' + RUN, password: 'Mock@1234' })
  const batchB = await post('/admin/user', { username: 'mock_batch_b_' + RUN, password: 'Mock@1234' })
  await post('/admin/user/batch-delete', { ids: [batchA, batchB] })
  const batchPage = await post('/admin/user/page', { pageNum: 1, pageSize: 10, keyword: 'mock_batch_' + RUN })
  expectTrue(batchPage && batchPage.records.length === 0, '批量删除后不应再查到用户')
  await post('/admin/user/delete', { id: '10001' }, { expect: 403 })
  await post('/admin/user', { password: 'Mock@1234' }, { expect: 400 })

  const beforePublic = await get('/admin/config/public')
  expectTrue(beforePublic && beforePublic.configs && 'system.logo' in beforePublic.configs, '公开配置应包含 system.logo')
  const logo = await upload('/admin/config/logo')
  expectTrue(logo && logo.url, 'Logo 上传应返回 url')
  const afterPublic = await get('/admin/config/public')
  expectTrue(afterPublic && afterPublic.configs['system.logo'] === logo.url, '上传后公开配置应带新 logo')

  section('WAREHOUSE 数据源')
  const dsPage = await get('/warehouse/datasource/list', { body: { pageNum: 1, pageSize: 10 } })
  expectTrue(dsPage && Array.isArray(dsPage.records), '数据源列表应返回分页 records')
  await get('/warehouse/datasource/types')
  await get('/warehouse/datasource/import-template', { file: true })
  await post('/warehouse/datasource/base', {})
  await post('/warehouse/datasource/detail', { id: '3001' })
  await post('/warehouse/datasource/validate', { type: 'mysql', host: '10.20.8.1', port: 3306 })
  await post('/warehouse/datasource/validate/saved', { id: '3001' })
  await post('/warehouse/datasource/api-test-all', { id: '3001' })
  await post('/warehouse/datasource/api-structure', { id: '3001' })
  await post('/warehouse/datasource/api-refresh', { id: '3001' })
  await post('/warehouse/datasource/tables', { id: '3001' })
  await post('/warehouse/datasource/tableFields', { id: '3001', tableName: 'sys_user' })
  const dsName = 'Mock 自检数据源-' + RUN
  const dsId = await post('/warehouse/datasource/add', { name: dsName, type: 'mysql', host: '10.20.8.88', port: 3306, database: 'mock_db', username: 'ai_user' })
  expectTrue(!!dsId, '新增数据源应返回 id')
  const dsList = await get('/warehouse/datasource/list', { body: { pageNum: 1, pageSize: 50, keyword: dsName } })
  expectTrue(dsList && dsList.records.some((item) => item.name === dsName), '数据源列表应出现新增项')
  const dsDetail = await post('/warehouse/datasource/detail', { id: dsId })
  expectTrue(dsDetail && dsDetail.name === dsName, '数据源详情应可读取')
  const copyId = await post('/warehouse/datasource/copy', { id: dsId })
  expectTrue(!!copyId, '复制数据源应返回新 id')
  await post('/warehouse/datasource/update', { id: dsId, name: dsName + '（改）', type: 'mysql' })
  await post('/warehouse/datasource/delete', { id: copyId })
  await post('/warehouse/datasource/delete', { id: dsId })
  await post('/warehouse/datasource/detail', { id: dsId }, { expect: 404 })
  await upload('/warehouse/datasource/import-excel')
  await post('/warehouse/datasource/validate', {}, { expect: 400 })

  section('WAREHOUSE 数据集 / 同步 / 物化 / SeaTunnel')
  const groupTree = await get('/warehouse/dataset/group/tree')
  expectTrue(Array.isArray(groupTree) && groupTree.length > 0, '数据集分组树应非空')
  const groupId = await post('/warehouse/dataset/group/save', { name: 'Mock 自检分组-' + RUN, pid: '0' })
  expectTrue(!!groupId, '新增分组应返回 id')
  await post('/warehouse/dataset/group/update', { id: groupId, name: 'Mock 自检分组（改）-' + RUN, pid: '0' })
  const groupTreeAfter = await get('/warehouse/dataset/group/tree')
  expectTrue(JSON.stringify(groupTreeAfter || []).includes('Mock 自检分组（改）-' + RUN), '分组树应包含改名后的分组')
  await post('/warehouse/dataset/group/delete', { id: groupId })
  await post('/warehouse/dataset/group/delete', { id: '11' }, { expect: 400 })
  const datasetPage = await post('/warehouse/dataset/list', { pageNum: 1, pageSize: 10 })
  expectTrue(datasetPage && Array.isArray(datasetPage.records), '数据集列表应返回分页 records')
  await post('/warehouse/dataset/detail', { id: '4001' })
  await post('/warehouse/dataset/listByGroup', { groupId: '11' })
  const fields = await post('/warehouse/dataset/fields', { tableId: '4001' })
  expectTrue(Array.isArray(fields) && fields.length > 0, '数据集字段应非空')
  const copiedField = await post('/warehouse/dataset/fields/copy', { tableId: '4001', fieldId: fields[0].id })
  expectTrue(copiedField && copiedField.name.indexOf('_copy') > 0, '复制字段名称应带 _copy')
  await post('/warehouse/dataset/fields/delete', { id: copiedField.id })
  await post('/warehouse/dataset/fields/calc/validate', { expression: 'cnt * 1.0' })
  await post('/warehouse/dataset/fields/calc/validate', { expression: 'drop table sys_user' }, { expect: 400 })
  const calcField = await post('/warehouse/dataset/fields/calc/save', { tableId: '4001', name: 'mock_calc', expression: 'cnt * 2' })
  expectTrue(calcField && calcField.extField === 1, '计算字段应标记 extField=1')
  await post('/warehouse/dataset/fields/batchEdit', { tableId: '4001', fields: [{ id: fields[0].id, displayName: '统计日期（改）' }] })
  const preview = await post('/warehouse/dataset/preview', { tableId: '4001' })
  expectTrue(preview && Array.isArray(preview.rows) && preview.rows.length > 0, '数据预览应返回行数据')
  await post('/warehouse/dataset/export', { id: '4001' })
  await post('/warehouse/dataset/refs', { id: '4001' })
  const datasetName = 'Mock 自检数据集-' + RUN
  const newDatasetId = await post('/warehouse/dataset/save', { name: datasetName, groupId: '11', datasourceId: '3001', type: 'sql', info: JSON.stringify({ sql: 'SELECT 1' }) })
  expectTrue(!!newDatasetId, '新增数据集应返回 id')
  await post('/warehouse/dataset/update', { id: newDatasetId, name: datasetName + '（改）', groupId: '11', datasourceId: '3001', type: 'sql', info: JSON.stringify({ sql: 'SELECT 2' }) })
  await post('/warehouse/dataset/syncToDoris', { id: newDatasetId })
  const dorisDataset = await post('/warehouse/dataset/detail', { id: newDatasetId })
  expectTrue(dorisDataset && Number(dorisDataset.dorisSync) === 1, '同步 Doris 后 dorisSync 应为 1')
  await post('/warehouse/dataset/delete', { id: newDatasetId })
  await post('/warehouse/dataset/detail', { id: newDatasetId }, { expect: 404 })
  await post('/warehouse/dataset/delete', { id: '4001' }, { expect: 400 })
  await post('/warehouse/dataset/save', { groupId: '11', datasourceId: '3001' }, { expect: 400 })

  const syncPage = await get('/warehouse/sync/list', { body: { pageNum: 1, pageSize: 10 } })
  expectTrue(syncPage && Array.isArray(syncPage.records), '同步任务列表应返回分页 records')
  await post('/warehouse/sync/detail', { id: '5001' })
  const syncId = await post('/warehouse/sync/create', { name: 'Mock 自检同步', sourceDatasourceId: '3001', sourceTable: 'mock_src', targetTable: 'mock_dst', syncMode: 'FULL' })
  expectTrue(!!syncId, '新增同步任务应返回 id')
  await post('/warehouse/sync/update', { id: syncId, name: 'Mock 自检同步（改）', sourceTable: 'mock_src', targetTable: 'mock_dst' })
  await post('/warehouse/sync/start', { id: syncId })
  const running = await post('/warehouse/sync/status', { id: syncId })
  expectTrue(running && running.status === 'RUNNING', '启动后同步状态应为 RUNNING')
  await post('/warehouse/sync/stop', { id: syncId })
  const stopped = await post('/warehouse/sync/status', { id: syncId })
  expectTrue(stopped && stopped.status === 'STOPPED', '停止后同步状态应为 STOPPED')
  const batch = await post('/warehouse/sync/restart-all-cdc', {})
  expectTrue(batch && batch.batchId, '批量重启应返回 batchId')
  const batchStatus = await post('/warehouse/sync/restart-all-cdc/status', { batchId: batch.batchId })
  expectTrue(batchStatus && batchStatus.status === 'SUCCESS', '批量重启状态应可查询')
  await post('/warehouse/sync/delete', { id: syncId })
  await post('/warehouse/sync/detail', { id: syncId }, { expect: 404 })
  await post('/warehouse/sync/create', { sourceTable: 'a', targetTable: 'b' }, { expect: 400 })

  const configs = await get('/warehouse/materialized/config/list')
  expectTrue(Array.isArray(configs) && configs.length > 0, '物化配置列表应非空')
  await post('/warehouse/materialized/config/detail', { id: '6001' })
  const matTableName = 'mv_' + RUN
  const matId = await post('/warehouse/materialized/config/add', { tableName: matTableName, description: '自检', refreshInterval: 600 })
  expectTrue(!!matId, '新增物化配置应返回 id')
  await post('/warehouse/materialized/config/update', { id: matId, tableName: matTableName, description: '自检（改）', enabled: 0, refreshInterval: 600 })
  const matDetail = await post('/warehouse/materialized/config/detail', { id: matId })
  expectTrue(matDetail && Number(matDetail.enabled) === 0, '物化配置更新后应生效')
  await post('/warehouse/materialized/refresh', { tableName: 'mv_user_daily' })
  await post('/warehouse/materialized/refresh-all', {})
  await post('/warehouse/materialized/config/delete', { id: matId })
  await post('/warehouse/materialized/config/detail', { id: matId }, { expect: 404 })
  await post('/warehouse/materialized/config/add', { tableName: 'mv_user_daily' }, { expect: 400 })

  const jobs = await get('/warehouse/seatunnel/jobs', { body: { pageNum: 1, pageSize: 10 } })
  expectTrue(jobs && Array.isArray(jobs.records), 'SeaTunnel 列表应返回分页 records')
  const jobSample = jobs.records[0]
  expectTrue(
    !!jobSample && !!jobSample.jobType && jobSample.createTime !== undefined && jobSample.readRowCount !== undefined && jobSample.writeRowCount !== undefined,
    'SeaTunnel 列表字段应对齐后端 VO（jobType/createTime/readRowCount/writeRowCount）'
  )
  await post('/warehouse/seatunnel/jobs/detail', { jobId: 'st-1001' })
  await post('/warehouse/seatunnel/jobs/stop', { jobId: 'st-1001' })
  const stoppedJob = await post('/warehouse/seatunnel/jobs/detail', { jobId: 'st-1001' })
  expectTrue(stoppedJob && stoppedJob.status === 'CANCELED', '停止后作业状态应为 CANCELED')
  const restarted = await post('/warehouse/seatunnel/jobs/restart', { jobId: 'st-1001' })
  expectTrue(!!restarted && restarted.oldJobId === 'st-1001' && !!restarted.newJobId, '重启应回传旧/新作业 ID')
  expectTrue(restarted.newJobStatus === 'RUNNING', '重启回传的新作业状态应为 RUNNING')
  const newJob = await post('/warehouse/seatunnel/jobs/detail', { jobId: restarted.newJobId })
  expectTrue(newJob && newJob.status === 'RUNNING', '重启后新作业详情状态应为 RUNNING')
  const oldJobAfterRestart = await post('/warehouse/seatunnel/jobs/detail', { jobId: 'st-1001' })
  expectTrue(oldJobAfterRestart && oldJobAfterRestart.status === 'CANCELED', '重启后旧作业应保持 CANCELED')
  const jobsAfterRestart = await get('/warehouse/seatunnel/jobs', { body: { pageNum: 1, pageSize: 1 } })
  expectTrue(
    jobsAfterRestart && jobsAfterRestart.records[0] && jobsAfterRestart.records[0].jobId === restarted.newJobId,
    '重启后新作业应按 create_time 倒序排在列表首位'
  )

  section('BI 驾驶舱 / 模板')
  const tree = await get('/bi/panel/tree')
  expectTrue(Array.isArray(tree) && tree.length > 0, '驾驶舱目录树应非空')
  await get('/bi/panel/my-published')
  await get('/bi/panel/home')
  await get('/bi/panel/home-scope/list')
  await post('/bi/panel/detail', { id: '7101' })
  await post('/bi/panel/published', { id: '7102' })
  await post('/bi/panel/published/chart-data', { panelId: '7102', chartId: '71021' })
  const panelId = await post('/bi/panel/save', { name: 'Mock 自检大屏', folder: '自检' })
  const newPanelId = panelId && panelId.id ? panelId.id : panelId
  expectTrue(!!newPanelId, '新增驾驶舱应返回 id')
  await post('/bi/panel/update', { id: newPanelId, name: 'Mock 自检大屏（改）', folder: '自检' })
  await post('/bi/panel/rename', { id: newPanelId, name: 'Mock 自检大屏（重命名）' })
  const renamed = await post('/bi/panel/detail', { id: newPanelId })
  expectTrue(renamed && renamed.name === 'Mock 自检大屏（重命名）', '重命名后详情应生效')
  await post('/bi/panel/publish', { id: newPanelId, publishScope: 'ALL' })
  const publishInfo = await post('/bi/panel/publish-info', { id: newPanelId })
  expectTrue(publishInfo && publishInfo.published === true, '发布后 publish-info 应为已发布')
  await post('/bi/panel/view', { id: newPanelId })
  await post('/bi/panel/view/chart-data', { panelId: '7102', chartId: '71021' })
  await post('/bi/panel/view/filters', { id: newPanelId })
  const share = await post('/bi/panel/share', { panelId: newPanelId, shareType: 'USER', targetId: '10002', targetName: '陈子墨', permission: 'VIEW' })
  expectTrue(share && share.id, '分享应返回记录 id')
  const shares = await post('/bi/panel/share/list', { panelId: newPanelId })
  expectTrue(Array.isArray(shares) && shares.length === 1, '分享列表应包含新增分享')
  await post('/bi/panel/share/delete', { id: share.id })
  const link = await post('/bi/panel/link', { id: newPanelId, linkType: 'EXTERNAL' })
  expectTrue(link && link.token, '外链应返回 token')
  const links = await post('/bi/panel/link/query', { panelId: newPanelId })
  expectTrue(Array.isArray(links) && links.length === 1, '外链查询应返回新增外链')
  const scope = await post('/bi/panel/home-scope', { panelId: newPanelId, scopeType: 'ROLE', scopeId: '3', scopeName: '业务运营' })
  expectTrue(scope && scope.id, '首页范围应返回 id')
  await get('/bi/panel/home-scope/list', { body: { panelId: newPanelId } })
  await post('/bi/panel/home-scope/delete', { id: scope.id })
  await post('/bi/panel/set-home', { id: newPanelId })
  const home = await get('/bi/panel/home')
  expectTrue(home && String(home.id) === String(newPanelId), '设置首页后 home 应返回该大屏')
  await post('/bi/panel/set-default', { id: newPanelId })
  await post('/bi/panel/unset-default', { id: newPanelId })
  await post('/bi/panel/export-template', { id: newPanelId }, { file: true })
  await post('/bi/panel/unpublish', { id: newPanelId })
  await post('/bi/panel/refs/by-dataset', { datasetId: '4001' })
  await post('/bi/panel/delete', { id: newPanelId })
  await post('/bi/panel/detail', { id: newPanelId }, { expect: 404 })

  await get('/bi/template/list')
  await post('/bi/template/detail', { id: '8101' })
  const templateId = await post('/bi/template/save', { name: 'Mock 自检模板', category: 'ops' })
  expectTrue(templateId && templateId.id, '新增模板应返回 id')
  const used = await post('/bi/template/use', { templateId: templateId.id, panelName: '模板生成大屏' })
  expectTrue(used && used.id, '使用模板应返回新驾驶舱')
  await post('/bi/template/usages', { id: templateId.id })
  await post('/bi/template/apply', { templateId: templateId.id, panelId: used.id })
  await post('/bi/panel/delete', { id: used.id })
  await post('/bi/template/delete', { id: templateId.id })
  await post('/bi/template/detail', { id: templateId.id }, { expect: 404 })
  await upload('/bi/template/import')

  section('MONITOR 规则 / 渠道 / 告警 / 历史 / 日志')
  const rulePage = await post('/monitor/rule/page', { pageNum: 1, pageSize: 10 })
  expectTrue(rulePage && Array.isArray(rulePage.records), '监控规则分页应返回 records')
  await post('/monitor/rule/detail', { id: '501' })
  const rule = await post('/monitor/rule', { name: 'Mock 自检规则', cronExpression: '0 */5 * * * ?', alertLevel: 'MAJOR', channelIds: ['301'], metrics: [{ metricName: '错误率', field: 'error_rate', operator: '>', threshold: 5 }] })
  expectTrue(rule && rule.id, '新增规则应返回 id')
  await post('/monitor/rule/update', { id: rule.id, name: 'Mock 自检规则（改）', cronExpression: '0 */5 * * * ?', alertLevel: 'MAJOR' })
  const executed = await post('/monitor/rule/execute', { id: rule.id })
  expectTrue(executed && executed.eventId, '执行规则应生成告警事件')
  await post('/monitor/rule/toggle', { id: rule.id, enabled: 0 })
  const toggled = await post('/monitor/rule/detail', { id: rule.id })
  expectTrue(toggled && Number(toggled.enabled) === 0, '停用后规则 enabled 应为 0')
  await post('/monitor/rule/toggle', { id: rule.id, enabled: 1 })
  await post('/monitor/rule/reset-notification-count', { id: rule.id })
  await post('/monitor/rule/delete', { id: rule.id })
  await post('/monitor/rule/detail', { id: rule.id }, { expect: 404 })

  const channelPage = await post('/monitor/channel/page', { pageNum: 1, pageSize: 10 })
  expectTrue(channelPage && Array.isArray(channelPage.records), '通知渠道分页应返回 records')
  await post('/monitor/channel/detail', { id: '301' })
  const channel = await post('/monitor/channel', { name: 'Mock 自检渠道', type: 'EMAIL', emails: 'mock@aidemo.cn' })
  expectTrue(channel && channel.id, '新增渠道应返回 id')
  await post('/monitor/channel/update', { id: channel.id, name: 'Mock 自检渠道（改）', type: 'EMAIL', emails: 'mock@aidemo.cn' })
  await post('/monitor/channel/test', { id: channel.id })
  await post('/monitor/channel/toggle', { id: channel.id, enabled: 0 })
  await post('/monitor/channel/test', { id: channel.id }, { expect: 400 })
  await post('/monitor/channel/toggle', { id: channel.id, enabled: 1 })
  await post('/monitor/channel/delete', { id: channel.id })
  await post('/monitor/channel/detail', { id: channel.id }, { expect: 404 })
  await post('/monitor/channel/delete', { id: '301' }, { expect: 400 })

  const alertPage = await get('/monitor/alert-event/page', { body: { pageNum: 1, pageSize: 10 } })
  expectTrue(alertPage && Array.isArray(alertPage.records), '告警事件分页应返回 records')
  const unread = await get('/monitor/alert-event/unread', { body: { limit: 20 } })
  expectTrue(Array.isArray(unread), '未读告警应返回数组')
  const alertRecords = alertPage && Array.isArray(alertPage.records) ? alertPage.records : []
  const firstAlertId = alertRecords[0] ? alertRecords[0].id : '801'
  const batchAlertIds = alertRecords.slice(1, 3).map((item) => item.id)
  await post('/monitor/alert-event/detail', { id: firstAlertId })
  await post('/monitor/alert-event/read', { id: firstAlertId })
  await post('/monitor/alert-event/read-all', {})
  const unreadAfter = await get('/monitor/alert-event/unread', { body: { limit: 20 } })
  expectTrue(Array.isArray(unreadAfter) && unreadAfter.length === 0, '全部已读后未读列表应为空')
  await post('/monitor/alert-event/export', { status: 'SENT' }, { file: true })
  await post('/monitor/alert-event/delete', { id: firstAlertId })
  if (batchAlertIds.length) await post('/monitor/alert-event/batch-delete', batchAlertIds)
  await post('/monitor/alert-event/detail', { id: firstAlertId }, { expect: 404 })

  const historyPage = await post('/monitor/history/page', { pageNum: 1, pageSize: 10 })
  expectTrue(historyPage && Array.isArray(historyPage.records), '通知历史分页应返回 records')
  await post('/monitor/history/detail', { id: '901' })
  const logPage = await post('/monitor/log/page', { pageNum: 1, pageSize: 10 })
  expectTrue(logPage && Array.isArray(logPage.records), '监控日志分页应返回 records')
}

function report() {
  const missing = REQUIRED.filter((item) => !covered.has(item))
  const lines = []
  lines.push('Mock 覆盖率自检 @ ' + BASE)
  lines.push('端点清单：' + REQUIRED.length + ' 项，实际覆盖：' + (REQUIRED.length - missing.length) + ' 项')
  lines.push('请求次数：' + callCount + '，断言次数：' + assertionCount)
  if (missing.length) {
    lines.push('')
    lines.push('未覆盖端点：')
    missing.forEach((item) => lines.push('  - ' + item))
  }
  if (failures.length) {
    lines.push('')
    lines.push('失败明细：')
    failures.forEach((item) => lines.push('  - ' + item))
  }
  lines.push('')
  lines.push('PASS ' + (assertionCount - failures.length) + ' / ' + assertionCount + '，FAIL ' + failures.length)
  const okAll = missing.length === 0 && failures.length === 0
  lines.push(okAll ? 'RESULT: PASS' : 'RESULT: FAIL')
  console.log(lines.join('\n'))
  return okAll ? 0 : 1
}

run()
  .catch((error) => {
    failures.push('脚本异常：' + (error && error.stack ? error.stack : String(error)))
  })
  .finally(() => {
    process.exitCode = report()
  })
