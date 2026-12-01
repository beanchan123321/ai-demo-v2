import request from './request'

const STORE_KEY = 'ai-demo-micro-apps'

/** 内置兜底清单：后端注册中心不可用时保证 shell 仍能加载已部署微应用 */
export const DEFAULT_MICRO_APPS = [
  {
    appCode: 'admin-api',
    appName: '系统管理',
    entryUrl: '/micro/admin-api/remoteEntry.js',
    routePrefix: '/system',
    version: '1.0.0',
    description: '用户、角色、菜单、权限、组织、系统配置与微服务管理',
    sortOrder: 1,
    status: 1
  },
  {
    appCode: 'admin-log',
    appName: '日志管理',
    entryUrl: '/micro/admin-log/remoteEntry.js',
    routePrefix: '/log',
    version: '1.0.0',
    description: '操作日志、异常日志与访问审计',
    sortOrder: 2,
    status: 1
  },
  {
    appCode: 'data-warehouse',
    appName: '数据仓库',
    entryUrl: '/micro/data-warehouse/remoteEntry.js',
    routePrefix: '/warehouse',
    version: '1.0.0',
    description: '数据源、数据集、同步任务与物化表',
    sortOrder: 3,
    status: 1
  },
  {
    appCode: 'data-bi',
    appName: 'BI看板',
    entryUrl: '/micro/data-bi/remoteEntry.js',
    routePrefix: '/bi',
    version: '1.0.0',
    description: '驾驶舱与模板管理',
    sortOrder: 4,
    status: 1
  },
  {
    appCode: 'monitor',
    appName: '监控管理',
    entryUrl: '/micro/monitor/remoteEntry.js',
    routePrefix: '/monitor',
    version: '1.0.0',
    description: '监控规则、通知渠道、告警事件、通知历史与监控日志',
    sortOrder: 5,
    status: 1
  },
  {
    appCode: 'kb',
    appName: '知识库',
    entryUrl: '/micro/kb/remoteEntry.js',
    routePrefix: '/kb',
    version: '1.0.0',
    description: '知识库空间、树形分类、文档切片、审批与本体建模',
    sortOrder: 6,
    status: 1
  },
  {
    appCode: 'agent',
    appName: '智能体中心',
    entryUrl: '/micro/agent/remoteEntry.js',
    routePrefix: '/agent',
    version: '1.0.0',
    description: '多智能体编排、声明式 Skill 中心与对话轨迹工作台',
    sortOrder: 7,
    status: 1
  },
  {
    appCode: 'ontology',
    appName: '企业本体中枢',
    entryUrl: '/micro/ontology/remoteEntry.js',
    routePrefix: '/ontology',
    version: '1.0.0',
    description: '企业本体语义图谱、三绑定治理、业务对象360浏览器与血缘图',
    sortOrder: 8,
    status: 1
  }
]

export function readLocalMicroApps() {
  try {
    const raw = localStorage.getItem(STORE_KEY)
    return raw ? JSON.parse(raw) : null
  } catch {
    return null
  }
}

export function writeLocalMicroApps(list) {
  localStorage.setItem(STORE_KEY, JSON.stringify(list))
}

/** 拉取启用清单：优先后端注册中心，失败回落本地/内置清单 */
export async function fetchEnabledMicroApps() {
  try {
    const res = await request({ url: '/admin/micro-app/enabled', method: 'get', silent: true })
    if (Array.isArray(res.data)) return res.data
  } catch {
    // 后端不可用时保持前端可运行
  }
  const local = readLocalMicroApps()
  return (local || DEFAULT_MICRO_APPS).filter((m) => m.status === 1)
}
