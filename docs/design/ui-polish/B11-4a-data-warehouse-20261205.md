# B11-4a 数据仓库域骨架与令牌推广（2026-12-05）

任务：ADV-221 / Story ADV-215 / Epic ADV-78
上游：`B11-3-agent-workbench-20261205.md`（首个业务域范式）

## 1. 本批范围

按计划 §4.5 的顺序，数据仓库是 B11-4 的第一站。口径与 B11-3 一致：

- 字面色值收敛到 `tokens.css`。
- 重复的展示元数据收敛成单一映射模块。
- 表格空态改用共享 `AiEmptyState`。
- **不改导航结构、不改品牌主色、不改后端契约、不改业务行为。**

写域：`web/apps/data-warehouse/**`、`web/packages/shared/**`、`docs/design/**`、`agents/tasks/**`。

## 2. 字面色值收敛（17 处 → 0）

| 原值 | 令牌 | 位置 |
| --- | --- | --- |
| `#409eff` | `--ai-color-info` | 数据源类型图标（MySQL） |
| `#f56c6c` | `--ai-color-danger` | 数据源类型图标（PostgreSQL / OpenGauss） |
| `#e6a23c` | `--ai-color-warning-strong` | 数据源类型图标（Doris） |
| `#67c23a` | `--ai-color-success` | 数据源类型图标（Excel） |
| `#909399` | `--ai-text-secondary` | SeaTunnel 统计标签、汇总说明、表单提示 |
| `#606266` | `--ai-text-regular` | 物化视图 SQL 预览与表单提示 |
| `#f5f7fa` | `--ai-bg-subtle` | 物化视图 SQL 预览底色 |
| `#fafafa` | `--ai-bg-faint` | API 数据源定义卡底色 |
| `#c0c4cc` | `--ai-text-placeholder` | Excel 上传区图标 |
| `#f0f0f0` | `--ai-border-light` | SeaTunnel 汇总说明分隔线 |
| `#f56c66` | `--ai-color-danger` | 物化视图 SQL 超 65535 字节的告警文字 |
| `#ecf5ff`（`--el-color-primary-light-9` 兜底） | `--ai-color-primary-tint` | 同步任务行「切换中」高亮 |

同时把内联 `style` 改为类：`.form-hint`、`.text-danger`、`.stat-value--muted`、`.excel-upload-icon`。模板里不再出现成串的 `style="color: …; font-size: …"`。

### 2.1 新增一个令牌

| 令牌 | 取值 | 理由 |
| --- | --- | --- |
| `--ai-icon-size-xl` | 40px | 展示型大图标（上传区、空态插图）。原为页面内 `font-size: 40px`，字号阶梯里没有这一档，直接映射到 `--ai-font-size-2xl`（24px）会明显缩小图标。 |

## 3. 数据源类型展示元数据去重

`DatasourceList.vue` 原来把「类型 → 标签文案」「类型 → `el-tag` type」「类型 → 图标颜色」写成三段互相独立的三元表达式链，新增一种数据源要改三处，且颜色直接写字面色值。

新增 `web/apps/data-warehouse/src/utils/datasourceTypeMeta.js`：

| 导出 | 作用 |
| --- | --- |
| `DATASOURCE_TYPE_META` | `mysql / postgresql / opengauss / doris / excel` 的 `label / tone / tagType` |
| `datasourceTypeMeta(type)` | 大小写无关查表，未登记类型回落 `neutral` |
| `datasourceTypeLabel / datasourceTypeTone / datasourceTypeTagType` | 三个消费入口，模板只调用函数 |

`tone` 是视觉语义，由 `.ds-type--primary/danger/warning/success/neutral` 五个类消费，颜色全部走令牌。**行为与原实现逐项对齐**：未登记类型仍然渲染 `el-tag` 的默认色（`tagType: ''`）与灰色图标（`tone: 'neutral'`）。

## 4. 空态统一

| 页面 | 原写法 | 现写法 |
| --- | --- | --- |
| `DatasourceList` | `el-empty` + `:image-size="80"` | `AiEmptyState compact` |
| `DatasetList`（字段元数据表） | `el-empty` + `:image-size="60"` | `AiEmptyState compact` |
| `DatasetList`（大屏引用） | `el-empty` + `:image-size="50"` + 内联 padding | `AiEmptyState compact` |
| `DatasetList`（监控引用） | 同上 | `AiEmptyState compact` |
| `SyncTaskList` | `el-empty` + `:image-size="80"` | `AiEmptyState compact` |
| `SeaTunnelMonitor` | `el-empty` + `:image-size="80"` | `AiEmptyState compact` |

`AiEmptyState` 统一了插图尺寸、上下留白与描述文字颜色；各页只保留业务文案。

## 5. 守卫扩展

`designTokens.spec.js` 的「应用层禁止消费未定义令牌」守卫改为按应用循环，本批纳入 `data-warehouse`：

```js
const GUARDED_APPS = ['agent', 'data-warehouse'];
```

后续每推一个域，往数组里加一个应用名即可，守卫随批次自然扩大覆盖面。

## 6. 顺手清偿

三个页面 `import { Search, RefreshLeft, … }` 引入但从未使用（`no-unused-vars` 报错）。本批改动文件已覆盖，直接删除未使用导入，`@web/data-warehouse/src` 的 ESLint error 由 6 → 1（剩余 1 条为 `main-standalone.js` 的历史缺陷，见 §8）。

## 7. 验证证据

| 项 | 命令 | 结果 |
| --- | --- | --- |
| 字面色值 | `rg -n "#[0-9a-fA-F]{3,8}\|rgba?\(\s*[0-9]" apps/data-warehouse/src` | 0 处 |
| 数据仓库构建 | `npm run build -w @web/data-warehouse` | 通过（8.82s） |
| 共享包单测 | `npm run test:unit` | 31 例通过，0 失败（新增 data-warehouse 守卫 1 例） |
| ESLint | `npx eslint apps/data-warehouse/src --quiet` | 1 error（`main-standalone.js:27 'appCode' is not defined`，历史缺陷），本批改动文件 0 error |
| GitNexus | `scripts/gitnexus.ps1 detect-changes -Scope compare -BaseRef HEAD~1` | 输出 `risk=critical`、1140 processes，唯一变更符号 `handleExcelImport` 与后端同名函数误关联；改动面仅 `web/apps/data-warehouse/**`、`web/packages/shared/**`、`docs/**`、`agents/tasks/**`，人工复核判定无真实跨域影响 |
| `git diff --check` | — | 通过 |

## 8. 遗留

1. **`main-standalone.js` 的 `appCode` 未定义**（`web/apps/{admin-api,data-bi,data-warehouse,admin-log,monitor}/src/main-standalone.js:27`）是同一处历史缺陷：5 个应用的独立启动入口都引用了未声明的 `appCode`，只有 agent / ontology / kb 写成了字面量。这是启动期 `ReferenceError`，属独立缺陷批次，未混入本批视觉改动。
2. `DatasetList.vue` 仍是大文件（约 97KB）。本批只做展示层收敛，未拆分组件——拆分属结构重构，需单独立项评估回归面。
3. 数据仓库页面仍使用 Element Plus 的 `--el-color-*` 变量若干处（Element 组件自身消费），本批只把页面自己写的 `--el-color-primary-light-9` 兜底换成令牌；组件库内部变量不在收敛范围。
