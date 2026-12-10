/**
 * 微应用运行时注册（ADV-130）。
 * 按后端 sys_micro_app 清单注册 5 个子应用路由：
 *   - 常规业务路由挂 Layout 下的 AdminLayout children；
 *   - data-bi 的公开查看路由（/bi/view、/bi/published）直挂根级，无布局壳。
 */
import { registerRemotes, loadRemote } from '@module-federation/enhanced/runtime';
import { defineAsyncComponent, reactive } from 'vue';
import { notifyWarning } from '@web/shared/utils/notify';
import { fetchEnabledMicroApps } from '@web/shared/src/microRegistry';

/** 已加载微应用（首页状态卡与菜单过滤使用） */
export const loadedModules = reactive([]);

const registeredPaths = new Set();
let setupPromise = null;

const TOP_LEVEL_PREFIXES = ['/bi/view', '/bi/published'];

function extractRoutes(remoteModule) {
  const def = remoteModule?.default ?? remoteModule;
  return Array.isArray(def) ? def : (def?.routes ?? []);
}

function normalizeEntry(entryUrl) {
  if (!entryUrl) return entryUrl;
  if (entryUrl.startsWith('http://') || entryUrl.startsWith('https://')) {
    try {
      const url = new URL(entryUrl);
      return url.pathname + url.search;
    } catch {
      return entryUrl;
    }
  }
  return entryUrl;
}

export function isRouteRegistered(path) {
  return registeredPaths.has(path);
}

export function setupMicroModules(router) {
  if (setupPromise) return setupPromise;
  setupPromise = (async () => {
    let modules;
    try {
      modules = await fetchEnabledMicroApps();
    } catch (error) {
      console.error('[micro] 微应用清单加载失败:', error);
      notifyWarning('微应用清单加载失败，仅可访问主框架功能');
      return loadedModules;
    }

    const enabled = modules.filter((m) => m.status === 1 || m.status === undefined);
    registerRemotes(
      enabled.map((m) => ({ name: m.appCode, entry: normalizeEntry(m.entryUrl), type: 'esm' })),
      { force: true }
    );

    await Promise.all(
      enabled.map(async (m) => {
        let routes;
        try {
          routes = extractRoutes(await loadRemote(`${m.appCode}/routes`));
        } catch (error) {
          console.error(`[micro] ${m.appCode} 路由加载失败:`, error);
          loadedModules.push({ ...m, state: 'error', routeCount: 0 });
          return;
        }

        for (const route of routes) {
          if (!route?.path || !route?.component) continue;
          const routePath = route.path.startsWith('/') ? route.path : '/' + route.path;
          registeredPaths.add(routePath);
          const exposeName = route.component.replace(/^\.\//, '');
          const routeDef = {
            path: route.path,
            name: route.name || `micro-${m.appCode}-${route.path}`,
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
          };
          if (TOP_LEVEL_PREFIXES.some((p) => route.path.startsWith(p))) {
            router.addRoute(routeDef);
          } else {
            router.addRoute('Layout', routeDef);
          }
        }

        loadedModules.push({ ...m, state: 'ready', routeCount: routes.length });
      })
    );

    // catchall 兜底竞态修复：直接访问未注册路由时先匹配到 NotFound，注册完成后
    // 强制重解析当前路径，避免"刷新弹回 dashboard"的不稳定表现
    if (router.currentRoute.value.name === 'NotFound') {
      const currentPath = router.currentRoute.value.fullPath;
      const resolved = router.resolve(currentPath);
      if (resolved.name !== 'NotFound') {
        return router.replace(currentPath);
      }
    }
    return loadedModules;
  })();
  return setupPromise;
}
