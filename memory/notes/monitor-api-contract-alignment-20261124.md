---
topic: monitor-service 前端契约对齐（ADV-127）
conclusion: monitor 微前端对接 monitor-service 的路径/方法/请求体逐条对齐要点与 URL 去 ID 后的易错点
source: ADV-127 会话（vue_developer）
last_verified: 2026-11-24
class: pattern
---

# monitor-service 前端契约对齐要点

## 现状

`web/apps/monitor` 五页面（ADV-118）按记忆中的 V1 口径实现，实际契约以 v2 `api/monitor-service` Controller + DTO 为准，二者存在 6 处偏差，逐条核对后已修复（ADV-127）。

## 根因

- URL 去 ID 改造后，同一资源族方法不统一：`alert-event/page` 与 `unread` 是 GET（豁免清单），`detail/read/batch-delete/export` 是 POST body；沿用旧 GET 直觉会 400/415。
- 请求体类型严格：`ToggleRequest.enabled` 是 Boolean（传 0/1 靠 Jackson 强转）、`batch-delete` 是 `List<Long>`（传逗号字符串直接 400）、`AlertEventExportSo.ids` 是 `List<Long>`。
- 部分端点字段名与直觉不一致：alert 事件已读字段是 `siteRead`（mock 用 `read`）；`/warehouse/dataset` 只有 `/list` 没有 `/page`；`MonitorLogPageQuery.ruleId` 是 `@NotNull`，无规则上下文时前端必须不发请求。

## 结论

- 导出下载：共享 request 对 Blob 直接返回 body，拿不到 headers；用 `transformResponse: [(data, headers) => [data, headers?.['content-disposition']]]` 返回数组可穿过拦截器（拦截器对数组原样返回），文件名解析优先 `filename*=UTF-8''`。
- responseType=blob 会把 HTTP 200 + JSON 错误体当文件，需检查 `blob.type.includes('application/json')` 并抛业务文案。
- e2e 核对契约：抓 `page.on('response')` 记录 method/url/body 即可证明「URL/方法与契约一致」，mock 未实现的端点用 404 记录而非绕过；Playwright 里 `localhost` 会命中 ::1 而 vite 监听 127.0.0.1，要用 `127.0.0.1`。

## 复用条件

任何微应用对接 v2 服务时，先读该服务 Controller 的 `@GetMapping/@PostMapping` 与 DTO 字段类型（尤其 ID 去改造的豁免清单），不要按 V1 前端封装照抄；写域受限时 mock 偏差只记录不改。
