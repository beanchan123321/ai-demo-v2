import { createRouter, createWebHistory } from 'vue-router'
import { isRouteRegistered, setupMicroModules } from '@/registry/micro'
import { getToken, isTokenExpired, getUser } from '@web/shared/src/auth'

const routes = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/Login.vue'),
    meta: { title: '登录' }
  },
  {
    path: '/',
    name: 'Layout',
    component: () => import('@/layout/AdminLayout.vue'),
    meta: { requiresAuth: true },
    redirect: '/home',
    children: [
      {
        path: 'home',
        name: 'Home',
        component: () => import('@/views/Home.vue'),
        meta: { title: '首页' }
      }
    ]
  },
  { path: '/:pathMatch(.*)*', name: 'NotFound', redirect: '/home' }
]

const router = createRouter({ history: createWebHistory(), routes })

router.beforeEach(async (to) => {
  const token = getToken()
  document.title = to.meta?.title ? `${to.meta.title} · 企业智能中枢` : '企业智能中枢'

  if (to.meta?.requiresAuth && (!token || isTokenExpired())) {
    return { path: '/login', query: to.fullPath === '/home' ? {} : { redirect: to.fullPath } }
  }
  if (to.path === '/login' && token && !isTokenExpired()) {
    return getUser() ? '/home' : true
  }

  if (token && (to.meta?.requiresAuth || to.name === 'NotFound')) {
    const rawPath = to.redirectedFrom?.fullPath || to.fullPath
    try {
      await setupMicroModules(router)
    } catch (error) {
      console.error('[micro] 模块注册失败:', error)
    }
    // 刷新直达微应用页面：NotFound 兜底后再跳回原始路径（防自我重定向死循环）
    if (to.redirectedFrom && to.fullPath !== rawPath && isRouteRegistered(rawPath)) {
      return rawPath
    }
  }
  return true
})

export default router
