// @AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar 整改：S6551 meta.title 字符串收窄、S7751 concat 改 flat
//@AI-GEN:2026-10-22 [MOD] by [GLM] CHB
//AI-GEN:2026-11-11 [MOD] by [GLM] CHB 新增路由级权限守卫：meta.perm（字符串/数组任一命中）不满足则拦截回首页并提示，先封大屏编辑器 URL 直达
// @AI-GEN:2026-11-15 [FIX] by [GLM] CHB 高风险页面补路由级 meta.perm（码名取 mysql/init 各页面查看码种子，UI 第一道门，不影响后端鉴权）
import { createRouter, createWebHistory } from 'vue-router';
import { ElMessage } from 'element-plus';
import { getToken, clearAuth, getMustChangePwd, isTokenExpired } from '@/utils/authStorage';
import { hasPermission } from '@/utils/permission';

const routes = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/Login.vue'),
    meta: { title: '登录' }
  },
  {
    path: '/bi/view/:linkId',
    name: 'BiPublicView',
    component: () => import('@/views/bi/dashboard/ViewPanel.vue'),
    meta: { title: 'BI看板查看' }
  },
  {
    path: '/bi/published/:panelId',
    name: 'BiAuthorizedView',
    component: () => import('@/views/bi/dashboard/ViewPanel.vue'),
    meta: { title: 'BI看板查看', requiresAuth: true }
  },
  {
    path: '/',
    component: () => import('@/layout/AdminLayout.vue'),
    meta: { requiresAuth: true },
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'Dashboard',
        component: () => import('@/views/Dashboard.vue'),
        // 首页驾驶舱通栏由页面内 mainFlush 动态控制（驾驶舱视图开、工作台视图关）
        meta: { title: '首页' }
      },
      {
        path: 'system/user',
        name: 'UserList',
        component: () => import('@/views/user/UserList.vue'),
        meta: { title: '用户管理', perm: 'user:view' }
      },
      {
        path: 'system/role',
        name: 'RoleList',
        component: () => import('@/views/role/RoleList.vue'),
        meta: { title: '角色管理', perm: 'role:view' }
      },
      {
        path: 'system/menu',
        name: 'MenuList',
        component: () => import('@/views/menu/MenuList.vue'),
        meta: { title: '菜单管理', perm: 'menu:view' }
      },
      {
        path: 'system/permission',
        name: 'PermissionList',
        component: () => import('@/views/permission/PermissionList.vue'),
        meta: { title: '权限管理', perm: 'permission:view' }
      },
      {
        path: 'system/dept',
        name: 'DepartmentList',
        component: () => import('@/views/dept/DepartmentList.vue'),
        meta: { title: '组织管理', perm: 'dept:view' }
      },
      //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR 角色组管理
      {
        path: 'system/role-group',
        name: 'RoleGroupList',
        component: () => import('@/views/role/RoleGroupList.vue'),
        meta: { title: '角色组管理', perm: 'role-group:view' }
      },
      // @AI-GEN:2026-11-12 [NEW] by [GLM] ZR 系统配置（系统名称/版本/版权维护；菜单与按钮权限走 DB 种子）
      {
        path: 'system/config',
        name: 'SystemConfig',
        component: () => import('@/views/system/SystemConfig.vue'),
        meta: { title: '系统配置' }
      },
      //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB 系统消息（每人只能看自己的消息）
      {
        path: 'system/message',
        name: 'SysMessage',
        component: () => import('@/views/system/SysMessage.vue'),
        meta: { title: '系统消息' }
      },
      //@AI-GEN:2026-11-24 [NEW] by [Codex] ADV-129 微服务管理（V2 /admin/micro-app 契约，菜单可见性由 sys_role_menu 下发）
      {
        path: 'system/micro-app',
        name: 'MicroAppManage',
        component: () => import('@/views/system/MicroAppManage.vue'),
        meta: { title: '微服务管理', perm: 'micro:view' }
      },
      //@AI-GEN:2026-10-13 [NEW] by [GLM] ZR 强制修改密码
      {
        path: '/change-password',
        name: 'ChangePassword',
        component: () => import('@/views/ChangePassword.vue'),
        meta: { title: '修改密码' }
      },
      {
        path: 'log/operation',
        name: 'OperationLog',
        component: () => import('@/views/log/OperationLog.vue'),
        meta: { title: '操作日志' }
      },
      {
        path: 'log/exception',
        name: 'ExceptionLog',
        component: () => import('@/views/log/ExceptionLog.vue'),
        meta: { title: '异常日志' }
      },
      {
        path: 'log/access',
        name: 'AccessAuditLog',
        component: () => import('@/views/log/AccessAuditLog.vue'),
        meta: { title: '访问审计' }
      },
      // ── BI 数据分析（保留大屏和模板）──────────────────────
      {
        path: 'bi/dashboard',
        name: 'BiDashboard',
        component: () => import('@/views/bi/dashboard/index.vue'),
        meta: { title: 'BI看板管理', perm: 'bi:panel:list' }
      },
      {
        path: 'bi/dashboard/editor/:id?',
        name: 'BiDashboardEditor',
        component: () => import('@/views/bi/dashboard/Editor.vue'),
        //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB 编辑器属编辑面：无 bi:panel:edit/add 权限不得进入（含 URL 直达）
        meta: { title: 'BI看板编辑器', perm: ['bi:panel:edit', 'bi:panel:add'] }
      },
      {
        path: 'bi/template',
        name: 'BiTemplate',
        component: () => import('@/views/bi/template/index.vue'),
        meta: { title: '模板管理', perm: 'bi:template:view' }
      },
      // 行/字段数据权限配置：原有页面与后端接口齐全但未挂路由（仅 URL 可达），补路由与权限门
      {
        path: 'bi/permission',
        name: 'BiPermission',
        component: () => import('@/views/bi/permission/index.vue'),
        meta: { title: '数据权限配置', perm: ['bi:permission:row', 'bi:permission:field'] }
      },
      {
        path: 'bi/meeting-board',
        name: 'BiMeetingBoard',
        component: () => import('@/views/bi/meeting-board/index.vue'),
        meta: { title: '会议看板' }
      },
      // ── 数据仓库 ─────────────────────────────────────
      {
        path: 'warehouse/datasource',
        name: 'WarehouseDatasource',
        component: () => import('@/views/warehouse/datasource/index.vue'),
        meta: { title: '数据源', perm: 'warehouse:datasource:manage' } //@AI-GEN:2026-11-12 [MOD] by [GLM] ZR 菜单改名同步
      },
      {
        path: 'warehouse/dataset',
        name: 'WarehouseDataset',
        component: () => import('@/views/warehouse/dataset/index.vue'),
        meta: { title: '数据集', perm: 'warehouse:dataset:manage' } //@AI-GEN:2026-11-12 [MOD] by [GLM] ZR 菜单改名同步
      },
      {
        path: 'warehouse/sync',
        name: 'WarehouseSync',
        component: () => import('@/views/warehouse/sync/index.vue'),
        meta: { title: '数据同步', perm: 'warehouse:sync:manage' }
      },
      {
        path: 'warehouse/seatunnel',
        name: 'WarehouseSeaTunnel',
        component: () => import('@/views/warehouse/seatunnel/index.vue'),
        meta: { title: 'SeaTunnel 监控', perm: 'warehouse:seatunnel:manage' }
      },
      {
        path: 'warehouse/materialized',
        name: 'WarehouseMaterialized',
        component: () => import('@/views/warehouse/materialized/index.vue'),
        meta: { title: '物化表配置', perm: 'warehouse:materialized:manage' }
      },
      // ── 智能监控告警 ────────────────────────────────────
      {
        path: 'monitor/rule',
        name: 'MonitorRuleList',
        component: () => import('@/views/monitor/RuleList.vue'),
        meta: { title: '监控规则管理', perm: 'monitor:rule:view' }
      },
      {
        path: 'monitor/channel',
        name: 'MonitorChannel',
        component: () => import('@/views/monitor/ChannelList.vue'),
        meta: { title: '通知渠道配置', perm: 'monitor:channel:view' }
      },
      {
        path: 'monitor/history',
        name: 'MonitorHistory',
        component: () => import('@/views/monitor/HistoryList.vue'),
        meta: { title: '通知历史', perm: 'monitor:history:view' }
      },
      //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（需求 5.9 告警管理页面）
      {
        path: 'monitor/alert-event',
        name: 'MonitorAlertEvent',
        component: () => import('@/views/monitor/AlertEventList.vue'),
        meta: { title: '告警管理', perm: 'monitor:alert-event:view' }
      },
      {
        path: 'monitor/log',
        name: 'MonitorLog',
        component: () => import('@/views/monitor/LogList.vue'),
        meta: { title: '监控执行记录' }
      },
      // 2026-11-24 ADV-129：V2 无 device/failover/vqa/metric 后端，对应页面与路由已一并裁掉。
    ]
  },
  // 未匹配路径兜底：避免直接访问未知地址时渲染空白页（登录态校验由 beforeEach 继续处理）
  {
    path: '/:pathMatch(.*)*',
    name: 'NotFound',
    redirect: '/dashboard'
  }
];

const router = createRouter({
  history: createWebHistory(),
  routes
});

// @AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S6551 meta.title 先做字符串类型收窄再插值、S7751 concat→flat（语义不变）
// @AI-GEN:2026-11-12 [NEW] by [GLM] ZR 浏览器标题消费系统配置（名称可维护；store 异步加载完成前用默认名）
import { useSystemConfigStore } from '@/store/systemConfig';
router.beforeEach((to, from, next) => {
  //AI-GEN:2026-11-11 [MOD] by [GLM] CHB（品牌文案：AI Admin→驾驶舱）
  const sysConfigStore = useSystemConfigStore();
  const pageTitle = typeof to.meta.title === 'string' ? to.meta.title : '';
  document.title = pageTitle
    ? `${pageTitle}${sysConfigStore.titleSuffix || ' - AI Admin管理系统'}`
    : sysConfigStore.fullName || 'AI Admin管理系统';
  const token = getToken();
  const tokenExpired = isTokenExpired(token);

  if (to.matched.some(r => r.meta.requiresAuth) && (!token || tokenExpired)) {
    // Token 缺失或已过期，清除并跳转登录
    clearAuth();
    next('/login');
  } else if (to.path === '/login' && token && !tokenExpired) {
    next('/dashboard');
    //@AI-GEN:2026-10-13 [NEW] by [GLM] ZR 强制改密拦截
  } else if (to.path !== '/change-password' && token && getMustChangePwd()) {
    // 强制改密：新账号/被重置密码的用户只能进入改密页
    next('/change-password');
  } else if (to.meta.perm && token) {
    //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB 路由级权限拦截：meta.perm（字符串或数组，任一命中即放行），否则提示并回首页
    const required = [to.meta.perm].flat();
    if (required.some(code => hasPermission(code))) {
      next();
    } else {
      ElMessage.warning('没有操作权限');
      next('/dashboard');
    }
  } else {
    next();
  }
});

export default router;
