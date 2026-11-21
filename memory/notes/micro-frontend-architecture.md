---
topic: 微前端体系（MF + Vite）落地模式
conclusion: shell 动态注册远端 + ./routes 契约 + MF singleton；@module-federation/vite 有四个必踩坑；种子 ID 段选段先 grep；dev 模式 registerRemotes 必须 type:'esm'
source: micro-frontend-architecture.md
last_verified: 2026-10-25
class: mixed
---

## 现状

v1 于 2026-10-25 落地微前端体系（3 个前端构建单元 + micro-app-manager 服务），e2e 13/13 通过。架构与坑位模式对 v2 前端拆分有直接参考价值；端口/ID 段等环境值为 v1 实态。

## 根因

主框架与业务模块需要独立构建部署又共享登录与菜单：采用 Module Federation 动态注册（shell 登录后拉启用应用列表 → registerRemotes → 读远端 ./routes 契约 addRoute → loadRemote 按需加载），菜单=动态菜单按已注册路由过滤。

## 结论

- **MF @module-federation/vite 四坑**：①插件无默认导出，必须 import { federation }；②runtime 包是 @module-federation/enhanced 2.x（无 1.x），registerRemotes/loadRemote 从 enhanced/runtime 导入；③Vite 8 默认 lightningcss 压缩报 Invalid empty selector → build.cssMinify:'esbuild'（Vite 8 不带 esbuild 需 root 补装）；④MF dts 插件要 tsconfig.json（每 app 一个 noEmit 的），Vue 文件 TS6054 警告仅降级。
- **dev 模式关键修复**：registerRemotes 必须带 type:'esm'（产物是 ESM，默认 classic script 加载报 #RUNTIME-008）。
- **路由守卫**：刷新直达模块路径时 NotFound 兜底→/home→守卫 next(rawPath) 恢复，必须加 to.fullPath !== rawPath 守卫否则自我重定向死循环（vue-router R0009）；动态路由必须 router.addRoute('Layout',{...}) 挂到主布局（Layout 路由要有 name），否则渲染在布局外。
- **产物与代理**：入口是 remoteEntry.js（无 mf-manifest.json）；entryUrl=/micro/<appCode>/remoteEntry.js；remoteEntry 内部 chunk 引用相对自身 URL 解析 → 反代 /micro/<appCode>/** 全链路同源即可，base 仅服务独立调试。
- **种子 ID 段约定**：菜单/权限/关联 ID 各有已用段边界（v1 实态：sys_menu 顶级已用至 982、sys_permission 已用至 1376+、关联 id 已用至 901+），新增选段先 grep 防撞；init 侧与运行库侧要双写防漂移。
- **陷阱**：docker compose build COPY 层缓存旧 jar → 必须 --no-cache；YAML 首行注释 @AI-GEN 不合法（snakeyaml 崩）必须 #//@AI-GEN；vite dev server 被 head 管道 SIGPIPE 杀死，输出必须落文件或后台运行。

## 复用条件

- v2 做前端拆分/微前端时直接套用四坑清单与 dev 修复；种子 ID 段纪律适用于 v2 的 sys_menu/sys_permission 演进；环境绑定值（端口段、分支归属）以 v2 当前仓库为准。
