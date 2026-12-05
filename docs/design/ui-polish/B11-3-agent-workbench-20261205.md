# B11-3 Agent 工作台改版（2026-12-05）

任务：ADV-220 / Story ADV-215 / Epic ADV-78
上游：`B11-1-site-audit-20261205.md`（审计）、`B11-2-token-shell-20261205.md`（令牌与外壳）

## 1. 本批范围

Agent 工作台是 B11 的首个业务域改版。按计划 §4.5 的约束，**视觉方向与导航形态未确认前只做骨架与令牌推广**：

- 收敛字面色值与零散 px 到 `tokens.css` 语义令牌。
- 空态/加载态/状态徽标改用共享组件。
- 运行轨迹、工具调用、审批卡片统一四类状态语义。
- **不改导航结构、不改品牌主色、不改后端接口、不改任何交互能力。**

写域：`web/apps/agent/**`、`web/packages/shared/**`、`docs/design/**`、`agents/tasks/**`。

## 2. 共享能力补齐

### 2.1 新增 `AiStatusBadge.vue`

审计发现工作台里同一种「运行状态」有三种表达：`el-tag` 的 `type`、页面自定义的 `.status-pill`、以及审批卡里手写的 `color="#d97706"`。本批新增共享徽标组件：

| 能力 | 说明 |
| --- | --- |
| `tone` | `running / success / danger / warning` 四类语义，非法值回落 `running` |
| `label` | 状态文案由调用方传入，组件不内置任何业务枚举或中文话术 |
| 视觉 | 圆点 + 文字，颜色全部走令牌；`running` 圆点呼吸动效，`prefers-reduced-motion` 下关闭 |

组件本身不含 `PENDING / COMPLETED` 之类后端枚举，业务枚举到 tone 的映射留在应用层（见 §2.2），换状态机不需要改共享包。

### 2.2 状态语义集中到单一模块

`web/apps/agent/src/utils/workbenchFormatter.js` 新增：

| 导出 | 作用 |
| --- | --- |
| `RUN_STATUS_TONE` | 运行状态 → tone 的唯一映射表（`PENDING/RUNNING/WAITING_APPROVAL/COMPLETED/FAILED/ABORTED/CANCELLED`） |
| `runStatusTone(status)` | 大小写无关查表；未登记状态回落 `running`，不会把未知状态渲染成失败态 |
| `traceStepTone(step)` | 轨迹步骤 → tone：审批待处理 = warning、审批驳回/护栏拦截 = danger、工具调用无结果 = running、其余 = success |

页面模板与 CSS 不再各自判断「这个状态该是什么颜色」，新增后端状态时只在此登记一处。

### 2.3 新增工作台令牌

`web/packages/shared/src/styles/tokens.css`：

| 令牌 | 取值 | 用途 |
| --- | --- | --- |
| `--ai-color-success-ink` | `#15803d` | 成功态文字（填充色在白底不可读） |
| `--ai-color-danger-ink` | 复用 `--ai-color-danger-strong` | 失败态文字 |
| `--ai-border-warning-soft` | 警告色 38% 混边框 | 审批卡描边 |
| `--ai-layout-workbench-history-width` | 270px | 历史栏宽度 |
| `--ai-layout-workbench-trace-width` | 540px | 轨迹抽屉宽度 |
| `--ai-layout-workbench-agent-select-width` | 250px | Agent 选择器宽度 |
| `--ai-layout-workbench-min-height` | 560px | 工作台最小高度 |
| `--ai-layout-workbench-viewport-offset` | 130px | 视口高度扣减（原 `calc(100vh - 130px)`） |
| `--ai-layout-workbench-confirm-label` | 88px | 二次确认卡标签列宽 |
| `--ai-layout-content-narrow` | 480px | 欢迎语等窄内容块最大宽度 |
| `--ai-status-dot-size` | 6px | 状态徽标圆点直径 |
| `--ai-font-family-mono` | 等宽字体栈 | 代码块、JSON、工具入参 |

## 3. 工作台骨架清单

| 区块 | 改版内容 | 保留的交互 |
| --- | --- | --- |
| 运行历史栏 | `el-skeleton` → `AiLoadingState`；空态 → `AiEmptyState`；状态标签 → `AiStatusBadge`；条目 hover/选中改令牌 | 刷新、点击切换历史运行 |
| 对话区 | 用户/助手气泡、欢迎语、步骤折叠统一令牌；流式占位 → `AiLoadingState`；回答状态 → `AiStatusBadge` | 发送、停止、复制回答、断线重连 |
| 编排步骤轨迹 | 步骤卡四类语义左边框；`DELEGATE` 与 `SKILL` 同色；JSON 详情等宽字体令牌化 | 步骤展开、工具入参/结果查看 |
| 高危审批卡 | 内联 `#d97706` → `--ai-color-warning-strong`；新增「待审批」徽标 | 批准、拒绝 |
| 二次确认卡 | 同上；标签列宽令牌化 | 确认、取消 |
| 意图澄清 | 选项组间距/字号令牌化 | 2+1 选项选择 |
| 轨迹抽屉 | 加载态 + 空态补齐；卡片四类语义左边框；「从此步重跑」的 `style="margin-left:auto"` → `.trace-replay` | 轨迹加载、瀑布图、单步重跑（管理员 + 调试模式） |
| 补充消息 | 气泡头与输入区令牌化 | 补充发送 |

## 4. 令牌映射（示例）

| 原写法 | 现写法 |
| --- | --- |
| `padding: 14px 16px` | `var(--ai-space-3) var(--ai-space-4)` |
| `border-radius: 10px` | `var(--ai-radius-md)` |
| `border-radius: 999px` | `var(--ai-radius-pill)` |
| `font-size: 12px / 13px / 14px` | `--ai-font-size-xs / -md / -base` |
| `font-weight: 500 / 600` | `--ai-font-weight-medium / -strong` |
| `line-height: 1.5 / 1.7` | `--ai-line-height-base / -loose` |
| `transition: all 0.2s` | `border-color/background-color + --ai-motion-fast + --ai-ease-standard` |
| `var(--ai-primary)` | `var(--ai-color-primary)` |
| `var(--ai-bg-elevated)` | `var(--ai-bg-subtle)` |
| `var(--ai-bg-surface)` | `var(--ai-bg-card)` |
| `var(--ai-border-subtle)` | `var(--ai-border-light)` |

后四个是**未定义变量**：`--ai-primary`、`--ai-bg-elevated`、`--ai-bg-surface`、`--ai-border-subtle` 在仓库中从未声明，浏览器静默丢弃整条样式，页面「能跑」但配色与边框全部失效。本批已全部替换为真实令牌。

剩余 px 仅为 1–3px 描边（hairline）与 1–2px 视觉微调，属细节而非尺度，未强行套用间距令牌。

## 5. 守卫

`web/packages/shared/tests/designTokens.spec.js` 新增两条约束：

1. 外壳令牌组补充 `--ai-layout-workbench-*` 四项，删除即红。
2. **应用层禁止消费未定义令牌**：遍历 `web/apps/agent/src/**` 的 `.vue/.js/.css`，任何 `var(--ai-*)` 必须在 `shared/styles` 中有定义，否则单测失败。本批以 `@web/agent` 为第一个纳管应用，后续批次按域追加。

## 6. 验证证据

| 项 | 命令 | 结果 |
| --- | --- | --- |
| 共享包单测 | `cd web; npm run test:unit` | 30 例通过，0 失败（含新增未定义令牌守卫） |
| Agent 构建 | `cd web; npm run build -w @web/agent` | 通过 |
| 字面色值 | `rg -n "#[0-9a-fA-F]{3,8}\|rgba?\(\s*[0-9]" AgentWorkbench/AgentManage/SkillManage` | 0 处 |
| ESLint（改动文件） | `npx eslint AgentWorkbench.vue workbenchFormatter.js AiStatusBadge.vue` | 0 error / 86 warning（全部为仓库既有 `vue/max-attributes-per-line` 等格式规则） |
| `git diff --check` | — | 通过（仅 LF→CRLF 提示） |
| Stylelint | — | 仓库未配置 stylelint（无脚本、无配置文件），本批不引入新工具链 |
| GitNexus | `scripts/gitnexus.ps1 detect-changes -Scope all` | 输出 `risk=critical`、1190 processes，**人工复核判定为同名符号误关联**：`createSessionId` 在前后端多处重名，图谱按名字合并；实际改动文件全部在 `web/**`，未触碰 `api/common/gateway/ops`，无跨写域影响 |

### 6.1 GitNexus 复核说明

`detect-changes` 报出的 8 个变更符号为：`createSessionId`（AgentWorkbench 内的前端函数）、`responseType`、`actionPayload`、`traceSummary`（组件内 const/ref）、`badges`、`prettyJson`（formatter 返回对象属性）、`外壳`、`阴影`（单测里的 describe 名）。

1190 条受影响流程全部由 `createSessionId` 这个名字牵引（登录/导出/聊天等后端流程各有一个同名函数）。按纪律对 CRITICAL 做文本复核：

- `git status` 改动面：`web/apps/agent/**`、`web/packages/shared/**`、`agents/tasks/**`。
- 无 Java / SQL / 网关 / 部署文件改动。
- 前端 `createSessionId` 仅在 `AgentWorkbench.vue` 内部生成会话 id 字符串，不导出、不被后端调用。

结论：无真实跨域影响，无需回归后端流程；该告警为图谱同名合并的已知噪声。

## 7. 未做与遗留

1. 导航结构、品牌主色、登录页主色均未改（待 Bean 决策，见 B11-2 §7）。
2. `AgentManage.vue:321`、`SkillManage.vue:235` 的 `resetFilters` 未使用错误为历史遗留，未在本批顺手改，避免与视觉批次混成一个大 diff。
3. 仓库约 283 条 `vue/*` 格式告警为存量，本批未新增；统一格式化建议单独一批。
4. `waterfall-track` 高度复用 `--ai-space-2`，语义上更接近「进度条高度」；若后续出现第二处消费，再提为独立令牌。
5. 浏览器手动冒烟未执行（本地无运行中的后端环境），交互能力以模板结构与构建产物校验为准。

