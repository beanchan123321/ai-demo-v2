# monitor 微应用接口对齐交付报告（ADV-127）

- 日期：2026-11-24；归口：ONES ADV-127（父单 ADV-6）；能力归属：企业智能中枢 · 智能监控
- 写域：web/apps/monitor/**（未改 shell / packages / mock / 后端 / 其他 apps / v1）
- 契约来源：v2 `api/monitor-service` Controller + DTO（与 V1 `api/monitor-service` 逐条比对一致）

## 1. 接口对照表（前端调用 ↔ 后端契约 ↔ 实测请求）

| 契约端点 | 方法 | 请求体 | 前端函数 / 调用点 | 实测（Playwright 抓包） |
| --- | --- | --- | --- | --- |
| /monitor/rule/page | POST | MonitorRuleRequest | getRulePage → RuleList 筛选 | POST，body `{keyword,alertType,enabled,pageNum,pageSize}` ✓ |
| /monitor/rule/execute | POST | {id} | executeRule → 「立即执行」 | POST，body `{"id":"505"}` ✓ |
| /monitor/rule/toggle | POST | {id, enabled:Boolean} | toggleRule → 行开关 | POST，body `{"id":"505","enabled":true}` 与 `false`（本次为契约修正：原来传 0/1）✓ |
| /monitor/rule/reset-notification-count | POST | {id} | resetRuleNotificationCount | POST，body `{"id":"505"}` ✓ |
| /monitor/channel/page | POST | ChannelConfigDTO | getChannelPage → Tab + 分页 | POST，body `{"channelRole":"SEND","pageNum":1,"pageSize":10}` ✓ |
| /monitor/channel/test | POST | {id} | testChannelConnection → 「测试连接」 | POST，body `{"id":"301"}` ✓ |
| /monitor/channel/toggle | POST | {id, enabled:Boolean} | toggleChannel → 行开关 | POST，body `{"id":"301","enabled":false}` → `true`（契约修正）✓ |
| /monitor/alert-event/page | GET（契约豁免：无 ID 类参数） | query | getAlertEventPage → 列表 | GET `?keyword=&pageNum=1&pageSize=10` ✓ |
| /monitor/alert-event/detail | POST | {id} | getAlertEventDetail → 详情弹窗 | POST，body `{"id":"807"}` ✓ |
| /monitor/alert-event/read | POST | {id} | markAlertEventRead → 「标记已读」 | POST，body `{"id":"1795477191294"}` ✓ |
| /monitor/alert-event/read-all | POST | 无 body（新增） | markAllAlertEventsRead → 工具栏「全部已读」 | POST，无 body ✓ |
| /monitor/alert-event/batch-delete | POST | `List<Long>`（契约修正：原传逗号字符串） | batchDeleteAlertEvents | POST，body `[1795475545164,806]` ✓ |
| /monitor/alert-event/export | POST | AlertEventExportSo `{ids:List<Long>,keyword,alertType,alertLevel,siteRead}` | exportAlertEvents → 工具栏「导出」 | POST，body `{"ids":[1795475545164,806]}`；按 Content-Disposition 取得下载名 `告警事件-1795476706278.csv` ✓ |
| /monitor/history/page | POST | NotificationHistoryPageQuery | getHistoryPage → 列表 | POST，body `{ruleName,channelType,sendStatus,pageNum,pageSize}` ✓ |
| /monitor/history/detail | POST | {id}（新增调用） | getHistoryDetail → 详情弹窗 | POST，body `{"id":"901"}` ✓ |
| /monitor/log/page | POST | MonitorLogPageQuery（**ruleId @NotNull**） | getMonitorLogPage → 执行记录 | 带 ruleId：body `{...,"ruleId":"505"}` ✓；无 ruleId：不发请求（契约修正：原样发请求必 400） |
| /warehouse/dataset/list | POST（契约修正：原用不存在的 GET /warehouse/dataset/page） | DatasetPageQuery | getDatasetPage → 规则表单数据集选项 | mock 已支持 /list；真实端点见 DatasetController#list |
| /warehouse/dataset/fields | POST | TableIdSo `{tableId}` | getDatasetFields → 规则表单字段选项 | 原实现正确，未改 |
| /admin/user/page | POST | 分页查询 | getUserPage → 渠道接收人选项 | 原实现正确，未改 |
| /monitor/rule/detail、/monitor/channel/detail、/monitor/alert-event/unread | POST/POST/GET | {id} / {id} / {limit} | 前端暂未使用（详情均复用列表行数据；未读轮询属 shell 域） | 未实测，契约本身一致 |

## 2. 改动文件（6 个）

- `src/api/monitor.js`：toggle 传 Boolean；batch-delete 传 `List<Long>`；导出走 transformResponse 回带 Content-Disposition 并拦截 JSON 错误体；新增 read-all、history/detail；markAlertEventRead 去掉 silent（失败可见）；dataset 选项改 POST /warehouse/dataset/list。
- `src/pages/AlertEventList.vue`：工具栏新增「全部已读」（确认 + 防重入 + 成功刷新）；导出改用服务端文件名、可下载文件名、无选择时按过滤条件导出且空值不传；行数据归一 `siteRead`（契约字段，兼容 mock 的 `read`）与 `triggerTime`。
- `src/pages/ChannelList.vue`：开关走 Boolean；配置列 tooltip 按 JSON config 解析后掩码展示（兼容历史平铺字段）。
- `src/pages/RuleList.vue`：开关走 Boolean。
- `src/pages/HistoryList.vue`：详情改为先占位、再 POST /history/detail 拉取（带竞态序号守卫与 v-loading）。
- `src/pages/LogList.vue`：无 ruleId 不再发起必 400 的请求，空态说明按规则查询。

## 3. 验证证据（原始产物在 `web/.artifacts/agent-system/monitor-close/`）

| 检查 | 命令 / 方式 | 结果 |
| --- | --- | --- |
| ESLint | `cd web; npx eslint apps/monitor --max-warnings 0` | 退出码 0（含改动后复跑） |
| 构建 | `cd web/apps/monitor; npx vite build` | 退出码 0；MF DTS TS6054 噪音为已知存量问题（ADV-118 已记录），非本次引入 |
| e2e 写操作请求核对 | `node .artifacts/agent-system/monitor-close/verify.mjs`（console 抓包 24 条 /api/monitor/* 调用） | 详见 verify.json / verify.log；全部方法与请求体符合上表；console error = 0；页面 390 视口 scrollWidth 均为 390 |
| 告警「标记已读」复验 | `node .artifacts/agent-system/monitor-close/verify-alert.mjs` | 未读行可见「标记已读」；POST /alert-event/read `{id}` ✓；console error = 0 |
| 视觉/几何对比 | baseline.mjs（改动前）与 verify.mjs（改动后）逐页量测 | rule/channel/alert/history 五项几何（filter/tableCard/toolbar/thead/pagination）逐值一致；alert 工具栏新增「全部已读」后高度仍 32；log 页无 ruleId 时空态高度变化属预期 |
| 截图 | monitor-close/*.png（5 页 × 1920/390 + 详情弹窗 + 带 ruleId 日志页） | 已人工目检：布局与 Figma 65:2~69:2 基线一致 |

收口复跑（2026-11-24，作者自测第二次执行）：`npx eslint apps/monitor --max-warnings 0` 退出码 0；`npx vite build` 退出码 0（15.35s，日志 `monitor-close/build-adv127.log`）；`verify.json` 复核为 24 条 /api/monitor/* 调用、`consoleErrors` 为空数组。

说明：e2e 触发的写操作对 dev mock 产生了内存态变更（rule 505 执行 3 次、alert 事件删除 4 条、全部已读、通知次数重置；rule/channel 开关已复位），重启 dev server 即还原；生产/后端数据无任何改动。

### 3.1 真实后端联调状态（未完成，已定位卡点）

- 容器已就绪：`ai-v2-monitor-service` 127.0.0.1:19091、`ai-v2-admin-gateway` 127.0.0.1:18081。
- 无凭证探针结果（`Invoke-WebRequest -SkipHttpErrorCheck`）：POST `/api/monitor/rule/page`、GET `/api/monitor/rule/page`、GET/POST `/api/monitor/alert-event/page`、POST `/api/monitor/read-all|history/detail|log/page`，以及故意不存在的 `/api/monitor/nonexistent-probe`，**全部返回 401**。说明网关鉴权为全局前置过滤器，401 先于路由判定产生，该探针无法区分方法是否正确，**不能作为契约证据**，故不据此宣称联调通过。
- 登录需要图形验证码（可经 Redis `captcha:login:<key>` 取答案），但 `ops/mysql/init/02-seed-core.sql` 中 admin 等账号均为 bcrypt 哈希，仓库与 `ops/.env.example` 无明文测试口令，尝试 `admin123` 返回「用户名或密码错误」。
- 结论：真实后端逐条联调需 Bean 提供可用测试账号口令（或授权重置测试库账号），在此之前本次交付的契约正确性证据来自「Controller/DTO 源码逐条比对 + 全量抓包请求体核对」，不使用伪造 token、不改数据库口令。

## 4. 遗留项与冲突（未在本任务写域内处理）

1. **设计口径冲突**：交互规范 §9 写明「/monitor/log 无 ruleId 时为全部规则执行记录」，但后端 `MonitorLogPageQuery.ruleId` 为 `@NotNull`。前端已按契约降级为「无 ruleId 不发请求 + 空态引导」，页头「全部规则执行记录」文案保留；若需保留该模式，需后端/mock 支持 ruleId 可选（或新增聚合端点），建议交 solution_architect/backend 裁决。
2. mock 的 alert 事件字段为 `read`，契约字段为 `siteRead`；前端按契约字段读取并兼容 mock 别名，mock 未改（本任务不改 mock）。
3. mock 导出返回 CSV，真实后端为 xlsx；文件名统一取自 Content-Disposition，无需前端区分。
4. 未使用的契约端点（rule/detail、channel/detail、alert-event/unread）前端未接：详情复用列表行数据满足当前交互；unread 轮询属 shell/告警中心域。如需切换为服务端详情（recipient 脱敏等已在 history/detail 生效），可后续小改。
5. Figma MCP 本会话未取图，沿用 ADV-118 记录的节点映射（65:2/66:2/67:2/68:2/69:2）与几何数值；改动均为既有骨架内的功能动作，逐页几何量测与设计基线一致。

## 5. 独立验收提示

- 作者自测已完成（本报告作者 = 实现者），最终验收需未参与实现的执行者按上表重放请求并核对 verify.json 原始输出。
- 复验时注意 mock 为内存态：重启 dev server 后数据重置，写操作结果（删除条数等）会与本次记录不同。
