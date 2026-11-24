const now = Date.now()
const day = 86400000
const iso = (offsetDays, hour = 9) => new Date(now - offsetDays * day + hour * 3600000).toISOString().slice(0, 19).replace('T', ' ')

const surnames = ['陈', '林', '周', '吴', '郑', '王', '李', '赵', '孙', '钱', '杨', '朱']
const given = ['子墨', '若曦', '云帆', '思远', '清和', '书瑶', '明轩', '雨桐', '嘉言', '星野']

export const departments = [
  { id: '1', parentId: '0', deptName: '企业智能中枢', leader: 'Bean', phone: '13800000001', status: 1, sortOrder: 1, createTime: iso(320) },
  { id: '2', parentId: '1', deptName: '平台研发中心', leader: '陈子墨', phone: '13800000002', status: 1, sortOrder: 1, createTime: iso(300) },
  { id: '3', parentId: '1', deptName: '数据智能中心', leader: '林若曦', phone: '13800000003', status: 1, sortOrder: 2, createTime: iso(300) },
  { id: '4', parentId: '1', deptName: '安全与运维中心', leader: '周云帆', phone: '13800000004', status: 1, sortOrder: 3, createTime: iso(280) },
  { id: '5', parentId: '2', deptName: '前端工程组', leader: '吴思远', phone: '13800000005', status: 1, sortOrder: 1, createTime: iso(260) },
  { id: '6', parentId: '2', deptName: '后端工程组', leader: '郑清和', phone: '13800000006', status: 1, sortOrder: 2, createTime: iso(260) },
  { id: '7', parentId: '3', deptName: '数据分析组', leader: '王书瑶', phone: '13800000007', status: 1, sortOrder: 1, createTime: iso(240) },
  { id: '8', parentId: '3', deptName: '算法平台组', leader: '李明轩', phone: '13800000008', status: 1, sortOrder: 2, createTime: iso(240) }
]

export const roles = [
  { id: '1', roleName: '超级管理员', roleCode: 'SYS_ADMIN', description: '拥有平台全部管理权限', deptId: null, sortOrder: 1, status: 1, userCount: 2, createTime: iso(360) },
  { id: '2', roleName: '数据审计员', roleCode: 'DATA_AUDITOR', description: '查看数据资产与审计日志，不可修改配置', deptId: null, sortOrder: 2, status: 1, userCount: 3, createTime: iso(340) },
  { id: '3', roleName: '业务运营', roleCode: 'BIZ_OPS', description: '驾驶舱查看与模板使用', deptId: '3', sortOrder: 3, status: 1, userCount: 6, createTime: iso(320) },
  { id: '4', roleName: '数据工程师', roleCode: 'DATA_ENGINEER', description: '数据源、数据集与同步任务维护', deptId: '3', sortOrder: 4, status: 1, userCount: 4, createTime: iso(300) },
  { id: '5', roleName: '安全管理员', roleCode: 'SEC_ADMIN', description: '安全策略、访问审计与权限复核', deptId: '4', sortOrder: 5, status: 1, userCount: 2, createTime: iso(280) },
  { id: '6', roleName: '只读访客', roleCode: 'GUEST_READONLY', description: '仅可浏览公开驾驶舱', deptId: null, sortOrder: 9, status: 0, userCount: 1, createTime: iso(120) }
]

export const users = Array.from({ length: 18 }, (_, i) => {
  const dept = departments[(i % 6) + 2]
  const role = roles[i % 5]
  return {
    id: String(10001 + i),
    username: i === 0 ? 'admin' : `user${String(i).padStart(2, '0')}`,
    realName: i === 0 ? 'Bean' : `${surnames[i % surnames.length]}${given[i % given.length]}`,
    phone: `138****${String(1000 + i).slice(-4)}`,
    email: `user${i}@aidemo.cn`,
    gender: i % 3,
    departmentId: dept.id,
    departmentName: dept.deptName,
    post: ['平台架构师', '前端工程师', '后端工程师', '数据分析师', '安全工程师', '产品经理'][i % 6],
    roleIds: role.id,
    roleNames: role.roleName,
    status: i === 17 ? 0 : 1,
    lastLoginTime: iso(i % 9, 8 + (i % 9)),
    lastLoginIp: `10.20.${i % 6}.${20 + i}`,
    createTime: iso(300 - i * 7)
  }
})

export const menus = [
  { id: '100', parentId: '0', menuName: '系统管理', menuType: 0, path: '', component: '', icon: 'Tools', sortOrder: 1, status: 1, visible: 1, children: [
    { id: '101', parentId: '100', menuName: '用户管理', menuType: 1, path: '/system/user', component: 'views/user/UserList', icon: 'User', sortOrder: 1, status: 1, visible: 1 },
    { id: '102', parentId: '100', menuName: '角色管理', menuType: 1, path: '/system/role', component: 'views/role/RoleList', icon: 'UserFilled', sortOrder: 2, status: 1, visible: 1 },
    { id: '103', parentId: '100', menuName: '菜单管理', menuType: 1, path: '/system/menu', component: 'views/menu/MenuList', icon: 'Menu', sortOrder: 3, status: 1, visible: 1 },
    { id: '104', parentId: '100', menuName: '权限管理', menuType: 1, path: '/system/permission', component: 'views/permission/PermissionList', icon: 'Lock', sortOrder: 4, status: 1, visible: 1 },
    { id: '140', parentId: '100', menuName: '组织管理', menuType: 1, path: '/system/dept', component: 'views/dept/DeptList', icon: 'OfficeBuilding', sortOrder: 5, status: 1, visible: 1 },
    { id: '2026111000000000202', parentId: '100', menuName: '系统配置', menuType: 1, path: '/system/config', component: 'views/system/SystemConfig', icon: 'Operation', sortOrder: 6, status: 1, visible: 1 },
    { id: '2026112300000000301', parentId: '100', menuName: '微服务管理', menuType: 1, path: '/system/micro-app', component: 'views/system/MicroAppManage', icon: 'Connection', sortOrder: 7, status: 1, visible: 1 }
  ] },
  { id: '143', parentId: '0', menuName: '日志管理', menuType: 0, path: '', component: '', icon: 'Notebook', sortOrder: 2, status: 1, visible: 1, children: [
    { id: '144', parentId: '143', menuName: '操作日志', menuType: 1, path: '/log/operation', component: 'views/log/OperationLog', icon: 'DocumentCopy', sortOrder: 1, status: 1, visible: 1 },
    { id: '145', parentId: '143', menuName: '异常日志', menuType: 1, path: '/log/exception', component: 'views/log/ExceptionLog', icon: 'WarningFilled', sortOrder: 2, status: 1, visible: 1 },
    { id: '146', parentId: '143', menuName: '访问审计', menuType: 1, path: '/log/access', component: 'views/log/AccessAuditLog', icon: 'View', sortOrder: 3, status: 1, visible: 1 }
  ] },
  { id: '850', parentId: '0', menuName: '数据仓库', menuType: 0, path: '', component: '', icon: 'Coin', sortOrder: 3, status: 1, visible: 1, children: [
    { id: '852', parentId: '850', menuName: '数据源', menuType: 1, path: '/warehouse/datasource', component: 'views/warehouse/datasource/index', icon: 'Connection', sortOrder: 1, status: 1, visible: 1 },
    { id: '853', parentId: '850', menuName: '数据集', menuType: 1, path: '/warehouse/dataset', component: 'views/warehouse/dataset/index', icon: 'Grid', sortOrder: 2, status: 1, visible: 1 },
    { id: '854', parentId: '850', menuName: '数据同步', menuType: 1, path: '/warehouse/sync', component: 'views/warehouse/sync/index', icon: 'Refresh', sortOrder: 3, status: 1, visible: 1 },
    { id: '856', parentId: '850', menuName: '物化表配置', menuType: 1, path: '/warehouse/materialized', component: 'views/warehouse/materialized/index', icon: 'SetUp', sortOrder: 4, status: 1, visible: 1 }
  ] },
  { id: '857', parentId: '0', menuName: '数据分析', menuType: 0, path: '', component: '', icon: 'DataAnalysis', sortOrder: 4, status: 1, visible: 1, children: [
    { id: '858', parentId: '857', menuName: '驾驶舱管理', menuType: 1, path: '/bi/dashboard', component: 'views/bi/dashboard/index', icon: 'FullScreen', sortOrder: 1, status: 1, visible: 1 },
    { id: '860', parentId: '857', menuName: '模板管理', menuType: 1, path: '/bi/template', component: 'views/bi/template/index', icon: 'Files', sortOrder: 2, status: 1, visible: 1 }
  ] }
]

export const permissions = Array.from({ length: 14 }, (_, i) => ({
  id: String(1001 + i),
  menuId: String(101 + (i % 5)),
  permName: ['查看用户', '新增用户', '编辑用户', '删除用户', '重置密码', '启用禁用', '查看角色', '分配权限', '查看菜单', '查看权限', '查看组织', '微服务查看', '微服务编辑', '系统配置'][i],
  permCode: ['user:view', 'user:add', 'user:edit', 'user:delete', 'user:reset-password', 'user:status', 'role:view', 'role:assign-permission', 'menu:view', 'permission:view', 'dept:view', 'micro:view', 'micro:edit', 'sys-config:edit'][i],
  permType: i % 3 === 0 ? 0 : 1,
  apiPath: ['/api/admin/user', '/api/admin/user', '/api/admin/user', '/api/admin/user', '/api/admin/user', '/api/admin/user', '/api/admin/role', '/api/admin/role', '/api/admin/menu', '/api/admin/permission', '/api/admin/dept', '/api/admin/micro-app', '/api/admin/micro-app', '/api/admin/config'][i],
  description: '权限点（演示数据）',
  status: 1,
  createTime: iso(300 - i)
}))

export const configs = {
  'system.name': '企业智能中枢',
  'system.version': 'v2.0.0',
  'system.copyright': '© 2026 ai-demo-v2 · Enterprise Intelligence Hub',
  'system.icp': '京ICP备2026000001号',
  'login.captcha.enabled': 'false',
  'security.sm4.enabled': 'false',
  'ai.assistant.enabled': 'true',
  'audit.retention.days': '180'
}

export const messages = Array.from({ length: 8 }, (_, i) => ({
  id: String(9001 + i),
  title: ['数据同步任务完成', '异常日志告警', '权限变更提醒', '物化表刷新完成', '安全巡检报告', '系统升级公告', '数据集被引用', '登录异常'][i],
  content: '这是一条来自企业智能中枢的系统消息（演示数据）。',
  type: ['success', 'warning', 'info', 'success', 'warning', 'info', 'info', 'danger'][i],
  msgType: ['SYSTEM', 'ALERT', 'NOTICE', 'SYSTEM', 'ALERT', 'NOTICE', 'NOTICE', 'ALERT'][i],
  source: ['调度中心', '智能监控', '权限中心', '数据仓库', '安全中心', '平台运维', '数据仓库', '认证中心'][i],
  sender: ['系统调度', '智能监控', 'Bean', '系统调度', '安全中心', '平台运维', '数据工程师', '认证中心'][i],
  read: i > 3,
  readFlag: i > 3 ? 1 : 0,
  createTime: iso(i, 10 + i)
}))

export const operationLogs = Array.from({ length: 26 }, (_, i) => ({
  id: String(70001 + i),
  module: ['用户管理', '角色管理', '数据仓库', '驾驶舱', '系统配置', '日志管理'][i % 6],
  operation: ['新增', '修改', '删除', '查询', '导出'][i % 5],
  description: `对${['用户', '角色', '数据集', '看板', '配置项'][i % 5]}执行${['新增', '修改', '删除', '查询', '导出'][i % 5]}操作`,
  httpMethod: ['POST', 'PUT', 'DELETE', 'GET'][i % 4],
  requestUri: ['/api/admin/user', '/api/admin/role/update', '/api/warehouse/dataset', '/api/bi/panel/list'][i % 4],
  requestParams: '{"pageNum":1,"pageSize":10}',
  executionTime: 18 + (i % 40) * 7,
  status: i % 9 === 0 ? 0 : 1,
  errorMsg: i % 9 === 0 ? '权限不足：缺少 user:edit' : '',
  operatorId: String(10001 + (i % 8)),
  operatorName: users[i % 8].realName,
  ip: `10.20.${i % 5}.${30 + i}`,
  requestId: `req-${now}-${i}`,
  createTime: iso(i % 12, 8 + (i % 10))
}))

export const exceptionLogs = Array.from({ length: 14 }, (_, i) => ({
  id: String(80001 + i),
  exceptionType: ['NullPointerException', 'TimeoutException', 'SQLException', 'IllegalArgumentException'][i % 4],
  message: ['任务参数缺失，无法启动同步', '调用数据源超时（30s）', '目标表字段不存在', '分页参数越界'][i % 4],
  stackTrace: `com.aidemo.api.warehouse.service.SyncService.run(SyncService.java:${120 + i})\n  at java.base/java.lang.Thread.run(Thread.java:840)`,
  requestUri: ['/api/warehouse/sync/start', '/api/warehouse/datasource/test', '/api/admin/user/page'][i % 3],
  operatorName: users[(i + 2) % 8].realName,
  ip: `10.20.2.${60 + i}`,
  createTime: iso(i, 7 + (i % 12))
}))

export const accessLogs = Array.from({ length: 20 }, (_, i) => ({
  id: String(90001 + i),
  username: users[i % 8].username,
  realName: users[i % 8].realName,
  requestUri: ['/api/admin/user/page', '/api/bi/panel/list', '/api/log/operation/page', '/api/warehouse/dataset/page'][i % 4],
  httpMethod: i % 3 === 0 ? 'GET' : 'POST',
  result: i % 7 === 0 ? 'DENIED' : 'ALLOWED',
  reason: i % 7 === 0 ? '权限不足' : '',
  ip: `10.20.4.${80 + i}`,
  userAgent: 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/141',
  createTime: iso(i % 10, 8 + (i % 12))
}))

export const datasources = Array.from({ length: 8 }, (_, i) => ({
  id: String(3001 + i),
  name: ['主业务库', '数据仓库 ODS', 'BI 语义库', '日志归档库', 'Doris 分析库', 'Elasticsearch 检索库', 'Redis 缓存', 'Milvus 向量库'][i],
  type: ['MySQL', 'MySQL', 'MySQL', 'MySQL', 'Doris', 'Elasticsearch', 'Redis', 'Milvus'][i],
  host: `10.20.8.${10 + i}`,
  port: [3306, 3306, 3306, 3306, 9030, 9200, 6379, 19530][i],
  database: ['sys_user', 'dw_ods', 'dw_bi', 'sys_log', 'dw_dwd', 'logs-*', 'cache', 'knowledge'][i],
  username: 'ai_user',
  status: i === 6 ? 0 : 1,
  lastTestTime: iso(i % 4, 9),
  createTime: iso(200 - i * 8)
}))

export const datasets = Array.from({ length: 12 }, (_, i) => ({
  id: String(4001 + i),
  name: ['用户增长日报', '登录活跃分析', '数据资产概览', '同步任务成功率', '驾驶舱访问排行', '告警趋势周报', '部门人力分布', '数据集引用关系', '权限变更审计', '物化表刷新耗时', 'AI 问答热度', '系统健康度'][i],
  groupName: ['运营分析', '安全审计', '平台运营'][i % 3],
  datasourceName: datasources[i % 5].name,
  sqlText: `SELECT date_format(create_time, '%Y-%m-%d') AS dt, count(*) AS cnt FROM ${['sys_user', 'sys_operation_log', 'bi_panel', 'dw_sync_task'][i % 4]} GROUP BY dt ORDER BY dt DESC`,
  rowCount: 1200 + i * 317,
  status: i === 11 ? 0 : 1,
  owner: users[i % 6].realName,
  updateTime: iso(i % 6, 11),
  createTime: iso(180 - i * 5)
}))

export const syncTasks = Array.from({ length: 8 }, (_, i) => ({
  id: String(5001 + i),
  name: ['用户主数据同步', '部门组织同步', '操作日志归档', 'BI 看板元数据', '数据资产目录', '告警事件同步', '知识库文档索引', '指标口径同步'][i],
  sourceName: datasources[i % 4].name,
  targetName: ['dw_ods', 'dw_dwd', 'dw_ads'][i % 3],
  sourceTable: ['sys_user', 'sys_dept', 'sys_operation_log', 'bi_panel', 'dw_dataset', 'monitor_alert_event', 'kb_document', 'metric_definition'][i],
  targetTable: ['ods_sys_user', 'ods_sys_dept', 'dwd_operation_log', 'ods_bi_panel', 'dwd_dataset', 'dwd_alert_event', 'dwd_kb_document', 'dwd_metric'][i],
  syncMode: i % 2 === 0 ? 'INCREMENTAL' : 'FULL',
  cron: ['0 */10 * * * ?', '0 0 2 * * ?'][i % 2],
  status: ['RUNNING', 'SUCCESS', 'FAILED', 'PENDING'][i % 4],
  lastRunTime: iso(i % 3, 10),
  lastDurationMs: 1800 + i * 940,
  lastRows: 1200 + i * 530,
  createTime: iso(150 - i * 6)
}))

export const materializedTables = Array.from({ length: 6 }, (_, i) => ({
  id: String(6001 + i),
  name: ['mv_user_daily', 'mv_login_active', 'mv_dataset_usage', 'mv_sync_health', 'mv_alert_trend', 'mv_panel_rank'][i],
  datasetName: datasets[i].name,
  refreshMode: ['CRON', 'MANUAL'][i % 2],
  cron: i % 2 === 0 ? '0 5 * * * ?' : '',
  status: ['SUCCESS', 'RUNNING', 'PENDING'][i % 3],
  lastRefreshTime: iso(i, 6),
  durationMs: 2400 + i * 700,
  rowCount: 4800 + i * 1200,
  createTime: iso(120 - i * 4)
}))

export const panels = Array.from({ length: 8 }, (_, i) => ({
  id: String(7101 + i),
  name: ['企业运营总览', '数据资产驾驶舱', '安全态势感知', 'AI 能力看板', '同步链路健康', '用户增长分析', '告警指挥中心', '知识管理概览'][i],
  status: i === 7 ? 0 : 1,
  published: i % 3 !== 0,
  chartCount: 4 + (i % 5),
  viewCount: 320 + i * 137,
  owner: users[i % 6].realName,
  folder: ['运营', '数据', '安全', 'AI'][i % 4],
  updateTime: iso(i % 7, 14),
  createTime: iso(160 - i * 7)
}))

export const templates = Array.from({ length: 6 }, (_, i) => ({
  id: String(8101 + i),
  name: ['运营周报模板', '安全审计模板', '数据质量模板', 'AI 洞察模板', '大屏指挥中心模板', '部门绩效模板'][i],
  category: ['运营', '安全', '数据', 'AI'][i % 4],
  chartCount: 3 + i,
  usageCount: 12 + i * 9,
  status: 1,
  owner: users[(i + 1) % 6].realName,
  updateTime: iso(i % 5, 16),
  createTime: iso(140 - i * 9)
}))

export const defaultMicroApps = [
  { id: '1', appCode: 'admin-api', appName: '系统管理', entryUrl: '/micro/admin-api/remoteEntry.js', routePrefix: '/system', version: '1.0.0', description: '用户、角色、菜单、权限、组织、系统配置与微服务管理', sortOrder: 1, status: 1, updateTime: iso(1) },
  { id: '2', appCode: 'admin-log', appName: '日志管理', entryUrl: '/micro/admin-log/remoteEntry.js', routePrefix: '/log', version: '1.0.0', description: '操作日志、异常日志与访问审计', sortOrder: 2, status: 1, updateTime: iso(2) },
  { id: '3', appCode: 'data-warehouse', appName: '数据仓库', entryUrl: '/micro/data-warehouse/remoteEntry.js', routePrefix: '/warehouse', version: '1.0.0', description: '数据源、数据集、同步任务与物化表', sortOrder: 3, status: 1, updateTime: iso(2) },
  { id: '4', appCode: 'data-bi', appName: '数据分析', entryUrl: '/micro/data-bi/remoteEntry.js', routePrefix: '/bi', version: '1.0.0', description: '驾驶舱与模板管理', sortOrder: 4, status: 1, updateTime: iso(3) },
  { id: '5', appCode: 'monitor', appName: '监控管理', entryUrl: '/micro/monitor/remoteEntry.js', routePrefix: '/monitor', version: '1.0.0', description: '监控规则、通知渠道、告警事件、通知历史与监控日志', sortOrder: 5, status: 1, updateTime: iso(3) }
]

export const overview = {
  dashboards: panels.slice(0, 4).map((p) => ({ id: p.id, name: p.name })),
  kpis: [
    { key: 'users', label: '平台用户', value: 1286, suffix: '人', trend: 12.4 },
    { key: 'panels', label: '在线驾驶舱', value: 48, suffix: '个', trend: 6.2 },
    { key: 'datasets', label: '数据资产', value: 326, suffix: '项', trend: 18.7 },
    { key: 'alerts', label: '今日告警', value: 17, suffix: '条', trend: -8.3 }
  ],
  capabilities: [
    { key: 'governance', name: '数据治理', desc: '数据源、数据集、元数据与质量规则统一治理', tone: 'brand', metric: '326 项资产' },
    { key: 'analytics', name: '数据分析', desc: '驾驶舱、模板与 AI 洞察，支撑经营决策', tone: 'ai', metric: '48 个看板' },
    { key: 'knowledge', name: '知识管理', desc: '企业知识库与向量检索，问答即取即用', tone: 'info', metric: '1.2 万文档' },
    { key: 'decision', name: 'AI 决策', desc: '自然语言问数、异常检测与预测建议', tone: 'success', metric: '92% 采纳率' },
    { key: 'monitor', name: '智能监控', desc: '指标、日志、链路与告警一体化观测', tone: 'warning', metric: '99.98% 可用' },
    { key: 'automation', name: '自动化执行', desc: '同步、物化与告警处置自动编排', tone: 'danger', metric: '36 条流水线' }
  ],
  activities: [
    { id: 1, title: '数据同步任务「用户主数据同步」执行成功', user: '系统调度', time: '3 分钟前', tone: 'success' },
    { id: 2, title: '驾驶舱「企业运营总览」发布新版本 v1.6', user: '林若曦', time: '18 分钟前', tone: 'info' },
    { id: 3, title: '检测到 2 条异常日志，已自动归并告警', user: '智能监控', time: '42 分钟前', tone: 'warning' },
    { id: 4, title: '角色「数据审计员」权限矩阵已更新', user: 'Bean', time: '1 小时前', tone: 'ai' },
    { id: 5, title: '物化表 mv_dataset_usage 刷新完成', user: '系统调度', time: '2 小时前', tone: 'success' }
  ]
}

/* ---------------- 角色组 ---------------- */

export const seatunnelJobs = [
  { jobId: 'st-1001', jobName: '用户主数据入湖', jobType: 'cdc_sync', engine: 'SeaTunnel Zeta', status: 'RUNNING', parallelism: 4, checkpointInterval: 30, readRowCount: 1286034, writeRowCount: 1286011, startTime: iso(1, 2), endTime: null, createTime: iso(1, 2), updateTime: iso(0, 9) },
  { jobId: 'st-1002', jobName: '订单明细增量同步', jobType: 'cdc_sync', engine: 'SeaTunnel Zeta', status: 'RUNNING', parallelism: 8, checkpointInterval: 60, readRowCount: 8654321, writeRowCount: 8654300, startTime: iso(2, 4), endTime: null, createTime: iso(2, 4), updateTime: iso(0, 9) },
  { jobId: 'st-1003', jobName: '商品维表全量', jobType: 'BATCH', engine: 'SeaTunnel Engine', status: 'FINISHED', parallelism: 2, checkpointInterval: 30, readRowCount: 48211, writeRowCount: 48211, startTime: iso(3, 1), endTime: iso(3, 3), createTime: iso(3, 1), updateTime: iso(3, 3) },
  { jobId: 'st-1004', jobName: '库存快照同步', jobType: 'BATCH', engine: 'SeaTunnel Zeta', status: 'FAILED', parallelism: 4, checkpointInterval: 30, readRowCount: 90211, writeRowCount: 0, startTime: iso(1, 6), endTime: iso(1, 7), createTime: iso(1, 6), updateTime: iso(1, 7) },
  { jobId: 'st-1005', jobName: '会员标签回写', jobType: 'BATCH', engine: 'SeaTunnel Engine', status: 'CANCELED', parallelism: 2, checkpointInterval: 30, readRowCount: 312004, writeRowCount: 312000, startTime: iso(5, 2), endTime: iso(4, 8), createTime: iso(5, 2), updateTime: iso(4, 8) },
  { jobId: 'st-1006', jobName: '渠道日报聚合', jobType: 'BATCH', engine: 'SeaTunnel Zeta', status: 'RUNNING', parallelism: 4, checkpointInterval: 60, readRowCount: 77410, writeRowCount: 77408, startTime: iso(0, 1), endTime: null, createTime: iso(0, 1), updateTime: iso(0, 10) }
]

export const roleGroups = [
  { id: '1', groupName: '平台治理组', groupCode: 'PLATFORM_GOV', description: '平台治理与配置复核', roleIds: ['1', '5'], roleNames: '超级管理员,安全管理员', memberCount: 4, sortOrder: 1, status: 1, createTime: iso(300) },
  { id: '2', groupName: '数据资产组', groupCode: 'DATA_ASSET', description: '数据源、数据集与物化表维护', roleIds: ['2', '4'], roleNames: '数据审计员,数据工程师', memberCount: 7, sortOrder: 2, status: 1, createTime: iso(280) },
  { id: '3', groupName: '经营分析组', groupCode: 'BIZ_ANALYTICS', description: '驾驶舱与模板使用', roleIds: ['3'], roleNames: '业务运营', memberCount: 9, sortOrder: 3, status: 1, createTime: iso(260) },
  { id: '4', groupName: '外部访客组', groupCode: 'GUEST', description: '只读访客归口', roleIds: ['6'], roleNames: '只读访客', memberCount: 2, sortOrder: 4, status: 0, createTime: iso(120) }
]

/* ---------------- 智能监控 ---------------- */

const monitorRuleNames = [
  '核心库连接数超限',
  '同步任务失败率异常',
  '驾驶舱查询耗时超阈值',
  '数据集质量分下降',
  '网关 5xx 比例升高',
  '定时任务连续失败',
  '磁盘使用率告警',
  '慢 SQL 数量突增'
]

export const monitorRules = monitorRuleNames.map((name, i) => ({
  id: String(501 + i),
  name,
  description: `${name}时触发通知，交由值班组处理`,
  cronExpression: ['0 */5 * * * ?', '0 0 * * * ?', '0 */15 * * * ?', '0 0 8 * * ?'][i % 4],
  frequencyType: i % 3 === 0 ? 'custom' : 'preset',
  alertMethods: i % 2 === 0 ? ['SITE', 'EMAIL'] : ['EMAIL'],
  alertLevel: ['CRITICAL', 'MAJOR', 'MINOR', 'WARNING'][i % 4],
  alertType: i % 4 === 3 ? 'SYSTEM' : 'DATASET',
  datasetId: i % 4 === 3 ? null : String(201 + (i % 5)),
  datasetName: i % 4 === 3 ? null : `业务明细数据集 ${(i % 5) + 1}`,
  channelIds: [String(301 + (i % 3))],
  channelNames: ['值班邮件', '运维短信', '企业微信机器人'][i % 3],
  notificationLimit: 5,
  notifiedCount: i % 3,
  enabled: i % 5 !== 4 ? 1 : 0,
  lastExecuteTime: iso(i % 3, 7 + (i % 8)),
  createTime: iso(90 - i * 4),
  metrics: [
    { metricName: `指标${(i % 3) + 1}`, field: ['error_rate', 'cost_ms', 'quality_score'][i % 3], operator: ['>', '>=', '<'][i % 3], threshold: [5, 800, 90][i % 3] }
  ]
}))

export const monitorChannels = Array.from({ length: 6 }, (_, i) => ({
  id: String(301 + i),
  name: ['值班邮件', '运维短信', '企业微信机器人', '管理层周报', '数据组邮件组', '告警webhook'][i],
  type: ['EMAIL', 'SMS', 'WEBHOOK', 'EMAIL', 'EMAIL', 'WEBHOOK'][i],
  targetUserIds: [String(10001 + i)],
  targetUserNames: users[i].realName,
  phoneNumber: i === 1 ? '138****8001' : null,
  emails: i % 3 === 0 ? 'oncall@aidemo.cn' : null,
  webhookUrl: i % 3 === 2 ? 'https://qyapi.example.com/hook/alert' : null,
  enabled: i === 5 ? 0 : 1,
  createTime: iso(80 - i * 6)
}))

export const alertEvents = Array.from({ length: 14 }, (_, i) => ({
  id: String(801 + i),
  ruleId: monitorRules[i % monitorRules.length].id,
  ruleName: monitorRuleNames[i % monitorRuleNames.length],
  channelId: monitorChannels[i % monitorChannels.length].id,
  channelName: monitorChannels[i % monitorChannels.length].name,
  recipient: users[(i + 2) % 8].realName,
  content: `【${['紧急', '重要', '次要', '提示'][i % 4]}】${monitorRuleNames[i % monitorRuleNames.length]} 已触发，请及时处理`,
  alertLevel: ['CRITICAL', 'MAJOR', 'MINOR', 'WARNING'][i % 4],
  status: ['SENT', 'FAILED', 'PENDING'][i % 3],
  errorMessage: i % 3 === 1 ? 'SMTP 550 收件人不可达' : null,
  // 与后端 MonitorAlertEvent 字段对齐：siteRead=站内已读，triggerTime=触发时间，notificationContent=告警内容
  siteRead: i % 4 === 0 ? 0 : 1,
  siteReadTime: i % 4 === 0 ? null : iso(i % 5, 7 + (i % 10)),
  read: i % 4 === 0 ? 0 : 1,
  alertType: i % 3 === 0 ? 'SYSTEM' : 'DATASET',
  notificationContent: `【${['紧急', '重要', '一般'][i % 3]}】${monitorRuleNames[i % monitorRuleNames.length]} 已触发，请及时处理`,
  traceId: `tr-${(700000 + i * 41).toString(16)}`,
  triggerTime: iso(i % 5, 6 + (i % 10)),
  createTime: iso(i % 5, 6 + (i % 10))
}))

export const notifyHistory = Array.from({ length: 18 }, (_, i) => ({
  id: String(901 + i),
  ruleName: monitorRuleNames[i % monitorRuleNames.length],
  channelName: monitorChannels[i % monitorChannels.length].name,
  recipient: users[(i + 1) % 8].realName,
  content: `【${['紧急', '重要', '次要', '提示'][i % 4]}】${monitorRuleNames[i % monitorRuleNames.length]} 已触发，请及时处理`,
  sendStatus: i % 7 === 3 ? 'FAILED' : 'SUCCESS',
  sendTime: iso(i % 6, 8 + (i % 9))
}))

export const monitorLogs = Array.from({ length: 22 }, (_, i) => ({
  id: String(1001 + i),
  level: ['INFO', 'WARN', 'ERROR'][i % 3],
  module: ['规则调度', '通知发送', '指标采集', '告警收敛'][i % 4],
  message: [
    '规则调度完成，扫描 128 个指标',
    '通知渠道响应超时，已进入重试队列',
    '指标采集失败：数据源连接被拒绝',
    '同类告警已合并，抑制 3 条重复通知'
  ][i % 4],
  traceId: `tr-${(900000 + i * 37).toString(16)}`,
  createTime: iso(i % 4, 5 + (i % 12))
}))

/* ---------------- 数据仓库扩展：分组 / 字段 / 物化配置 ---------------- */

export const datasetGroups = [
  { id: '11', parentId: '0', groupName: '运营分析', sortOrder: 1 },
  { id: '12', parentId: '0', groupName: '安全审计', sortOrder: 2 },
  { id: '13', parentId: '0', groupName: '平台运营', sortOrder: 3 }
]

const datasetFieldNames = ['dt', 'cnt', 'dimension', 'metric', 'ratio', 'updated_at']
const datasetFieldLabels = ['统计日期', '记录数', '维度值', '指标值', '占比', '更新时间']

export const datasetFields = datasets.flatMap((dataset) =>
  datasetFieldNames.map((name, fi) => ({
    id: String(Number(dataset.id) * 100 + fi + 1),
    tableId: dataset.id,
    originName: name,
    name,
    displayName: datasetFieldLabels[fi],
    groupType: fi < 2 ? 'dimension' : 'metric',
    type: ['string', 'bigint', 'string', 'decimal', 'double', 'datetime'][fi],
    deType: fi % 2,
    checked: 1,
    columnIndex: fi,
    extField: 0,
    fieldLength: null,
    isPrimary: fi === 0 ? 1 : 0,
    expression: null,
    createTime: dataset.createTime
  }))
)

export const materializedConfigs = materializedTables.map((table, i) => ({
  id: table.id,
  tableName: table.name,
  description: `${table.datasetName} 物化配置`,
  refreshSql: `REFRESH MATERIALIZED VIEW ${table.name}`,
  sortOrder: i + 1,
  enabled: i === 5 ? 0 : 1,
  refreshInterval: 300,
  createTime: table.createTime,
  updateTime: table.lastRefreshTime
}))

/* ---------------- 数据分析扩展：图表 / 分享 / 外链 / 首页范围 ---------------- */

export const panelCharts = panels.flatMap((panel, pi) =>
  Array.from({ length: 4 }, (_, ci) => ({
    id: String(Number(panel.id) * 10 + ci + 1),
    panelId: panel.id,
    name: ['趋势图', '分布图', '排行图', '指标卡'][ci],
    chartType: ['line', 'pie', 'bar', 'card'][ci],
    tableId: datasets[(pi + ci) % datasets.length].id,
    datasetName: datasets[(pi + ci) % datasets.length].name,
    config: JSON.stringify({ xAxis: 'dt', yAxis: 'cnt', legend: true }),
    sortOrder: ci + 1,
    createTime: panel.createTime
  }))
)

export const panelShares = [
  { id: '1', panelId: '7101', shareType: 'USER', targetId: '10002', targetName: '陈子墨', permission: 'VIEW', createBy: 'Bean', createTime: iso(12) },
  { id: '2', panelId: '7101', shareType: 'ROLE', targetId: '3', targetName: '业务运营', permission: 'VIEW', createBy: 'Bean', createTime: iso(11) },
  { id: '3', panelId: '7102', shareType: 'ROLE_GROUP', targetId: '2', targetName: '数据资产组', permission: 'EDIT', createBy: 'Bean', createTime: iso(9) }
]

export const panelLinks = [
  { id: '1', panelId: '7101', linkType: 'EXTERNAL', url: 'https://bi.example.com/panel/7101', token: 'mock-link-token-7101', expireTime: iso(-30), createBy: 'Bean', createTime: iso(10) },
  { id: '2', panelId: '7102', linkType: 'INTERNAL', url: '/bi/view/7102', token: 'mock-link-token-7102', expireTime: iso(-15), createBy: 'Bean', createTime: iso(8) }
]

export const homeScopes = [
  { id: '1', scopeType: 'ROLE_GROUP', scopeId: '2', scopeName: '数据资产组', panelId: '7101', panelName: '企业运营总览', createTime: iso(30) },
  { id: '2', scopeType: 'ROLE', scopeId: '3', scopeName: '业务运营', panelId: '7106', panelName: '用户增长分析', createTime: iso(20) }
]

export const templateUsages = panels.slice(0, 4).map((panel, i) => ({
  id: String(i + 1),
  templateId: templates[i % templates.length].id,
  templateName: templates[i % templates.length].name,
  panelId: panel.id,
  panelName: panel.name,
  createBy: panel.owner,
  createTime: panel.createTime
}))
