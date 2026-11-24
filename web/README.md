# ai-demo-v2 微应用前端

按微服务拆分的微前端工程：`apps/shell` 是主框架（登录、布局、动态菜单、微应用注册与加载），
其余每个 `apps/*` 对应一个可独立构建部署的业务微应用，通过 Module Federation 暴露 `./routes` 与页面组件。

## 微应用清单

| appCode | 对应微服务 | 端口 | 路由前缀 | 页面 |
| --- | --- | --- | --- | --- |
| admin-api | admin-api（系统管理） | 3002 | /system | 用户/角色/菜单/权限/组织/系统配置/微服务管理 |
| admin-log | admin-log（日志中心） | 3003 | /log | 操作日志/异常日志/访问审计 |
| data-warehouse | data-warehouse（数据仓库） | 3004 | /warehouse | 数据源/数据集/数据同步/物化表 |
| data-bi | data-bi（数据分析） | 3005 | /bi | 驾驶舱管理/模板管理 |

`admin-auth` 只提供网关鉴权，`admin-gateway` 只做路由，均无独立界面，因此不建 UI 微应用。

## 本地运行

```bash
cd web
npm install
npm run dev        # 同时启动 shell(3000) 与 4 个微应用
```

默认 `VITE_USE_MOCK=true`，shell 内置 mock API（`web/mock`）按 V2 后端契约返回数据，
没有 MySQL/Nacos/网关也能完整浏览与测试；接真实后端时在 `web/.env.local` 设 `VITE_USE_MOCK=false`
并配置 `VITE_PROXY_TARGET`。

## 微应用契约

- 每个微应用 `vite.config.js`：`base: '/micro/<appCode>/'`，暴露 `./routes` 与各页面。
- `src/routes.js`：`export default { routes: [{ path, name, component: './Xxx', meta: { title } }] }`。
- shell 从注册中心读取启用清单 → `registerRemotes(..., { type: 'esm' })` → 读取 `./routes` → `router.addRoute('Layout', ...)`。
- 微应用只写自己的目录；跨应用共享一律走 `@web/shared`。

## 交互规范

V1 的空值校验、合格性校验、300ms 加载提示、单一反馈、弹窗 85vh、搜索触发口径等要求已同步到
[`web/docs/INTERACTION-SPEC.md`](docs/INTERACTION-SPEC.md)，共享实现见
`packages/shared/src/processing.js`、`validators.js`、`components/FormDialog.vue`。

## 视觉基线（Figma `HMQcM06vmEIs2vjctF2Hjo`）

主色 #2563eb / #1d4ed8，墨色 #0f172a / #334155 / #64748b / #94a3b8，页面底 #f5f7fa，
卡片 #ffffff，描边 #e2e8f0，成功 #047857、警告 #b45309、危险 #b91c1c、信息 #1d4ed8、AI #6d28d9。
字体 Noto Sans SC，圆角 6 / 14，间距 4/8/12/16/20/24/32。
特效层：极光背景、玻璃拟态、卡片悬浮光晕、数字滚动、骨架微光、页面切换动效（尊重 prefers-reduced-motion）。
