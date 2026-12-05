# B11-4b 知识库域骨架与令牌推广（2026-12-05）

任务：ADV-222 / Story ADV-215 / Epic ADV-78
上游：`B11-4a-data-warehouse-20261205.md`（第二站，沿用同一口径）

## 1. 本批范围

按计划 §4.5 的顺序，知识库是 B11-4 的第二站。口径与 B11-3 / B11-4a 一致：

- 未定义令牌清零，字面色值收敛到 `tokens.css`。
- ECharts 主题从「读不存在的变量 + 硬编码兜底」改为读真实令牌。
- 加载态 / 空态改用共享 `AiLoadingState` / `AiEmptyState`。
- **不改导航结构、不改品牌主色、不改后端契约、不改业务行为。**

写域：`web/apps/kb/**`、`web/packages/shared/**`、`docs/design/**`、`agents/tasks/**`。

## 2. 未定义令牌（9 处 → 0）

这些变量在 `tokens.css` 里从来没有定义过，浏览器会静默丢弃整条声明：

| 旧变量 | 出现位置 | 替换为 |
| --- | --- | --- |
| `--ai-border-subtle` | `KbWikiManage` 3 处、`KbRagDebug` 1 处 | `--ai-border-light` |
| `--ai-bg-elevated` | `KbWikiManage` 1 处、`KbRagDebug` 1 处 | `--ai-bg-card` |
| `--ai-brand` | `KbRagDebug`、`KbInsights`、`AiGuardrailAndQuota` 各 1 处 | `--ai-color-primary` |

## 3. ECharts 主题读取（真实缺陷修复）

`KbInsights.vue` 与 `AiGuardrailAndQuota.vue` 原先各自手写一套读取逻辑，且全部指向不存在的变量：

```js
const brand = styles.getPropertyValue('--ai-brand').trim() || '#2563eb';
const accent = styles.getPropertyValue('--ai-success').trim() || '#10b981';
const border = styles.getPropertyValue('--ai-border-subtle').trim() || '#e2e8f0';
```

由于变量不存在，实际永远落到兜底 hex —— **换皮肤时图表颜色不会跟随**，页面主题与图表脱节，且字面色值散落在页面里。

新增 `web/apps/kb/src/utils/chartTheme.js`：

| 导出 | 作用 |
| --- | --- |
| `readChartTheme(root?)` | 从 `:root` 读取语义令牌，返回 `brand / accent / success / warning / danger / textPrimary / textSecondary / borderSubtle / bgElevated / labelOnFill / palette` |

实现要点：

- 颜色一律来自 `--ai-chart-category-1..7` 等语义令牌，**不保留字面色兜底**；令牌缺失时返回空串，由 ECharts 使用自身默认色，避免「令牌改了、图表还是旧色」的静默漂移。
- 两个页面共用同一模块，不再各写一份 `getComputedStyle` 逻辑。
- 散点标签 `color: '#ffffff'` 改为 `theme.labelOnFill`（`--ai-text-on-primary`）。

### 3.1 新增令牌

| 层级 | 令牌 | 取值 | 理由 |
| --- | --- | --- | --- |
| L1 | `--ai-palette-violet-500` | `#8b5cf6` | 饼图/散点需要第 5 类分类色 |
| L1 | `--ai-palette-pink-500` | `#ec4899` | 需要第 6 类分类色 |
| L2 | `--ai-chart-category-1` | `var(--ai-color-primary)` | 图表主色 |
| L2 | `--ai-chart-category-2` | `var(--ai-color-info)` | 次色 |
| L2 | `--ai-chart-category-3` | `var(--ai-color-success)` | 成功/正向 |
| L2 | `--ai-chart-category-4` | `var(--ai-color-warning-strong)` | 警告 |
| L2 | `--ai-chart-category-5` | `var(--ai-palette-violet-500)` | 分类补充 |
| L2 | `--ai-chart-category-6` | `var(--ai-palette-pink-500)` | 分类补充 |
| L2 | `--ai-chart-category-7` | `var(--ai-color-danger)` | 风险 |

分类色是「图表类别」而非「品牌/状态」，所以单独成组，避免把紫色、粉色塞进功能色语义。

## 4. 字面色值收敛（15 处 → 0）

| 页面 | 原值 | 现来源 |
| --- | --- | --- |
| `KbInsights` | `#2563eb / #0ea5e9 / #10b981 / #f59e0b / #ef4444 / #8b5cf6 / #ec4899 / #0f172a / #64748b / #e2e8f0 / #ffffff` | `--ai-chart-category-*`、`--ai-text-primary`、`--ai-text-secondary`、`--ai-border-light`、`--ai-bg-card`、`--ai-text-on-primary` |
| `AiGuardrailAndQuota` | `#2563eb / #10b981 / #64748b / #e2e8f0` | `--ai-chart-category-1/3`、`--ai-text-secondary`、`--ai-border-light` |

## 5. 加载态 / 空态统一（20 处）

| 页面 | 原写法 | 现写法 |
| --- | --- | --- |
| `AiAuditDashboard` | `el-skeleton :rows=6` | `AiLoadingState variant="list" :rows="6"` |
| `AiGuardrailAndQuota` | `el-skeleton :rows=8` | `AiLoadingState variant="list" :rows="8"` |
| `KbInsights` | 8 处 `el-skeleton`（2/5/6/8 行） | `AiLoadingState variant="list"` |
| `KbInsights` | 下钻抽屉 `el-empty` | `AiEmptyState` |
| `KbEvalManage` | `el-skeleton :rows=6` | `AiLoadingState variant="list" :rows="6"` |
| `KbRagDebug` | `el-skeleton :rows=6` + `el-empty` | `AiLoadingState` + `AiEmptyState` |
| `KbSpaceManage` | 组织树 `el-empty`、分类抽屉 `el-skeleton` + `el-empty` | `AiEmptyState compact` / `AiLoadingState` / `AiEmptyState`（操作按钮走 `#actions` 插槽） |
| `KbDocumentManage` | 目录树 / 分片抽屉 / 版本抽屉 3 处 `el-skeleton`，分享单位 `el-empty` | `AiLoadingState` / `AiEmptyState compact` |
| `KbWikiManage` | `el-skeleton :rows=10`、来源文档 `el-empty` | `AiLoadingState` / `AiEmptyState compact` |

`ai-shimmer` 类随 `el-skeleton` 一并移除——共享组件自带 shimmer 动画，不再依赖页面样式。

## 6. 守卫扩展

`designTokens.spec.js`：

```js
const GUARDED_APPS = ['agent', 'data-warehouse', 'kb'];
```

新增「图表分类色板」用例：`--ai-chart-category-1..7` 必须存在且能逐层解析为颜色。这样令牌被删改时，单测直接失败，而不是等图表静默退回默认色。

## 7. 顺手清偿

本批改动文件里的 5 条 `no-unused-vars` 一并清掉：

- `AiAuditDashboard.vue`：未使用的 `RefreshLeft`、`Search` 图标导入，以及从未被引用的 `resetLogs()`。
- `KbInsights.vue`：未使用的 `RefreshRight`、`Search` 图标导入。

`npx eslint apps/kb/src --quiet` 由 5 error → 0 error。

## 8. 验证证据

| 项 | 命令 | 结果 |
| --- | --- | --- |
| 字面色值 | `rg -n "#[0-9a-fA-F]{3,8}\|rgba?\(\s*[0-9]" apps/kb/src` | 0 处 |
| 未定义令牌 | `rg -n "ai-brand\|ai-border-subtle\|ai-bg-elevated" apps/kb/src` | 0 处 |
| 原生骨架/空态 | `rg -n "el-skeleton\|el-empty" apps/kb/src` | 0 处 |
| 知识库构建 | `npm run build -w @web/kb` | 通过（8.86s） |
| 共享包单测 | `npm run test:unit` | 33 例通过，0 失败（新增图表色板 1 例、kb 守卫 1 例） |
| ESLint | `npx eslint apps/kb/src --quiet` | 0 error |
| `git diff --check` | — | 通过 |

## 9. 遗留

1. `KbInsights.vue`、`KbDocumentManage.vue` 仍是大文件（>900 行）。本批只做展示层收敛，未拆组件——拆分属结构重构，需单独立项评估回归面。
2. `KbInsights` 的图表容器高度由 `.chart-box` 固定，加载态高度与之不完全一致，首屏会有轻微高度跳变；属视觉细节，可在后续统一图表骨架尺寸时处理。
3. 知识库仍有 Element Plus 组件内部消费的 `--el-color-*` 变量，不在本批收敛范围。
