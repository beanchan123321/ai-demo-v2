/**
 * shell 根路由与全局守卫（ADV-130）。
 * 守卫职责：登录态校验 -> 微应用路由注册 -> 强制改密拦截 -> 路由级权限拦截（meta.perm）。
 */
import { createRouter, createWebHistory } from 'vue-router';
import { notifyWarning } from '@web/shared/utils/notify';
import { getToken, clearAuth, getMustChangePwd, isTokenExpired } from '@web/shared/src/utils/authStorage';
import { hasPermission } from '@web/shared/src/utils/permission';
import { useSystemConfigStore } from '@web/shared/src/store/systemConfig';
import { isRouteRegistered, setupMicroModules } from '../registry/micro';

const routes = [
  {
    path: '/login',
    name: 'Login',
  component: () => import('../views/Login.vue'),
    meta: { title: '登录' }
  },
  {
    path: '/',
    name: 'Layout',
  component: () => import('../layout/AdminLayout.vue'),
    meta: { requiresAuth: true },
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'Dashboard',
  component: () => import('../views/Dashboard.vue'),
        meta: { title: '首页' }
      },
      {
        path: 'change-password',
        name: 'ChangePassword',
  component: () => import('../views/ChangePassword.vue'),
        meta: { title: '修改密码' }
      }
    ]
  },
  { path: '/:pathMatch(.*)*', name: 'NotFound', redirect: '/dashboard' }
];

const router = createRouter({ history: createWebHistory(), routes });

// 直达路径恢复只允许一次：恢复到无权限路由会被守卫弹回 /dashboard，
// 若不设上限会形成 "恢复 -> 弹回 -> 再恢复" 的导航风暴（ADV-130 实测）。
const restoredPaths = new Set();
let lastPermRejectPath = '';
let lastPermRejectAt = 0;

router.beforeEach(async (to) => {
  const sysConfigStore = useSystemConfigStore();
  const pageTitle = typeof to.meta.title === 'string' ? to.meta.title : '';
  document.title = pageTitle
    ? `${pageTitle}${sysConfigStore.titleSuffix || ' - 企业智能中枢'}`
    : sysConfigStore.fullName || '企业智能中枢';

  const token = getToken();
  const tokenExpired = isTokenExpired(token);

  if (to.meta.requiresAuth && (!token || tokenExpired)) {
    clearAuth();
    return { path: '/login', query: to.fullPath === '/dashboard' ? {} : { redirect: to.fullPath } };
  }
  if (to.path === '/login' && token && !tokenExpired) {
    return '/dashboard';
  }

  if (token && (to.meta?.requiresAuth || to.name === 'NotFound')) {
    const rawFullPath = to.redirectedFrom?.fullPath || to.fullPath;
    const rawPath = rawFullPath.split('?')[0].split('#')[0];
    // 仅在未知/兜底路由（直达微应用子路由或刷新恢复）时阻塞等待微应用注册；
    // 跳转到已注册静态路由（如登录后进 /dashboard）时改为后台预加载，避免卡顿几秒
    const needsSyncSetup = Boolean(to.redirectedFrom) || to.name === 'NotFound';
    if (needsSyncSetup) {
      try {
        await setupMicroModules(router);
      } catch (error) {
        console.error('[micro] 模块注册失败:', error);
      }
      if (to.redirectedFrom && to.fullPath !== rawFullPath && isRouteRegistered(rawPath)) {
        if (restoredPaths.has(rawPath)) {
          return true;
        }
        restoredPaths.add(rawPath);
        return rawFullPath;
      }
    } else {
      void setupMicroModules(router).catch((error) => {
        console.error('[micro] 模块注册失败:', error);
      });
    }
  }

  // 强制改密：新账号/被重置密码的用户只能进入改密页
  if (token && getMustChangePwd() && to.path !== '/change-password') {
    return '/change-password';
  }

  // 路由级权限拦截：meta.perm（字符串或数组，任一命中即放行）
  if (token && to.meta?.perm) {
    const required = [to.meta.perm].flat();
    if (!required.some((code) => hasPermission(code))) {
      const now = Date.now();
      if (to.fullPath !== lastPermRejectPath || now - lastPermRejectAt > 3000) {
        lastPermRejectPath = to.fullPath;
        lastPermRejectAt = now;
        notifyWarning('没有操作权限');
      }
      return '/dashboard';
    }
  }

  return true;
});

export default router;
