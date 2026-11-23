import { registerRemotes, loadRemote } from '@module-federation/enhanced/runtime'
import { defineAsyncComponent, reactive } from 'vue'
import { ElMessage } from 'element-plus'
import { fetchEnabledMicroApps } from '@web/shared/src/microRegistry'

/** 已加载微应用（首页状态卡与菜单过滤使用） */
export const loadedModules = reactive([])

const registeredPaths = new Set()
let setupPromise = null

function extractRoutes(remoteModule) {
  const def = remoteModule?.default ?? remoteModule
  return Array.isArray(def) ? def : (def?.routes ?? [])
}

function normalizeEntry(entryUrl) {
  if (!entryUrl) return entryUrl
  // 开发态统一走同源 /micro 代理，避免跨域与嵌套路由下的相对解析问题
  if (entryUrl.startsWith('http://') || entryUrl.startsWith('https://')) {
    try {
      const url = new URL(entryUrl)
      return url.pathname + url.search
    } catch {
      return entryUrl
    }
  }
  return entryUrl
}

export function isRouteRegistered(path) {
  return registeredPaths.has(path)
}

export function setupMicroModules(router) {
  if (setupPromise) return setupPromise
  setupPromise = (async () => {
    let modules
    try {
      modules = await fetchEnabledMicroApps()
    } catch (error) {
      console.error('[micro] 微应用清单加载失败:', error)
      ElMessage.warning('微应用清单加载失败，仅可访问主框架功能')
      return loadedModules
    }

    const enabled = modules.filter((m) => m.status === 1 || m.status === undefined)
    registerRemotes(
      enabled.map((m) => ({ name: m.appCode, entry: normalizeEntry(m.entryUrl), type: 'esm' })),
      { force: true }
    )

    for (const m of enabled) {
      let routes
      try {
        routes = extractRoutes(await loadRemote(`${m.appCode}/routes`))
      } catch (error) {
        console.error(`[micro] ${m.appCode} 路由加载失败:`, error)
        loadedModules.push({ ...m, state: 'error', routeCount: 0 })
        continue
      }

      for (const route of routes) {
        if (!route?.path || !route?.component) continue
        registeredPaths.add(route.path)
        const exposeName = route.component.replace(/^\.\//, '')
        router.addRoute('Layout', {
          path: route.path,
          name: `micro-${m.appCode}-${route.name || route.path}`,
          component: defineAsyncComponent({
            loader: () => loadRemote(`${m.appCode}/${exposeName}`),
            delay: 160,
            timeout: 20000
          }),
          meta: {
            title: route.meta?.title || route.name || m.appName,
            requiresAuth: true,
            microApp: m.appCode,
            microAppName: m.appName,
            ...route.meta
          }
        })
      }

      loadedModules.push({ ...m, state: 'ready', routeCount: routes.length })
    }

    return loadedModules
  })()
  return setupPromise
}
