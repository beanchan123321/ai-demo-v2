# UI 收口 · 交接（ADV-122）

## Figma 证据（实测读数）

| nodeId | 位置 | 读数 |
| --- | --- | --- |
| 47:459 / 47:460 / 47:462 | 47:2 用户管理 状态列胶囊 | h24、rounded 4、px 9、border 1px #e2e8f0、bg success-soft #ecfdf5、Noto Sans SC Regular 12px / leading 12、color #047857，无圆点 |
| 47:191 / 47:192 | 47:2 Main Content | Container x=32 y=24 → 水平内边距 32、顶部 24 |
| 60:173 / 60:174 | 60:2 数据同步 Main Content | Container x=24 y=24 w1624 → 水平内边距 24、顶部 24 |
| 60:328 | 60:2 状态胶囊 | h20、px7、r4、bg #f1f5f9、color #64748b（紧凑变体） |
| 57:367 / 57:369 | 57:2 操作日志 状态胶囊 | h20、px7、r4、bg #f0f9eb、border #e1f3d8、color #047857 |
| 35:136 | 35:6 首页缩略图容器 | 210.28×112 |

## 改动清单（前后对照）

1. `web/packages/shared/src/components/StatusTag.vue`：999px 圆角+圆点 → h24/r4/px9/1px #e2e8f0/12px 400 无圆点；新增 size="sm"（h20/px7）；tone-neutral 文字改 var(--ink-500)。此前各页用 :deep 反向覆盖成该形态，本次收敛回共享组件。
2. 删除与共享默认重复的 :deep 覆盖（admin-api）：UserList、RoleList、RoleGroupList、PermissionList、MenuList、DeptList、SystemMessageList（h24/px9 块 + `.dot` 隐藏，共 7 处）。
3. 数据仓库 DatasourceList / SyncTaskList：:deep 块收敛为 h20/px7 尺寸覆盖；tone-neutral 块删除（与共享默认一致）。
4. admin-log OperationLog：:deep 收敛为 h20/px7；删除 gap / border transparent / radius / 字号冗余行与 `.dot` 隐藏；tone-success/danger 保留（= Figma 57:367 实测色）；dlg-status 仅删 `.dot` 死规则。
5. `web/apps/shell/src/views/Home.vue`：静态 dashboard-thumb.png → /overview kpis 驱动的 SVG 迷你柱+趋势线（无新依赖），aria-label 承载数据摘要；空态「暂无指标」。
6. `web/apps/shell/src/layout/AdminLayout.vue`：新增 is-warehouse 路由类，/warehouse content padding 24px；默认 / 首页 / 移动端不变。

## 验证结果

- `npx eslint packages/shared apps/shell --max-warnings 0` → exit 0；触及的 10 个页面文件 eslint → exit 0。
- Playwright（probe.mjs，`web/.artifacts/agent-system/ui-polish/`）：7 路由 × 1920/390 截图；全部 documentElement.scrollWidth === 视口宽（1920 / 390），无横向溢出；console error 0（bi 首次因 dev server 热重启 404，重试后 0，见 probe-retry.json）。
- StatusTag 实测：system h24/r4/px9 #047857/#ecfdf5/#e2e8f0 无圆点；warehouse h20/px7；log h20/px7 #f0f9eb/#e1f3d8。
- 首页数据驱动证明：probe-retry.json 记录 /api/overview 返回 kpis 1286/48/326/17，DOM 渲染柱高 72/44/60/35（log 归一化公式复算一致），aria-label=「平台用户 1286人 · 在线驾驶舱 48个 · 数据资产 326项 · 今日告警 17条」，4 个缩略图全部渲染 SVG。
- ONES：ADV-122（任务，父 ADV-4，受托人 BeanChan），开工流转「进行中」，完工流转「完成」。

## 遗留项

- tokens.css 全局 `.el-tag { border-radius: 999px }` 只作用于原生 Element Plus el-tag（DatasetList 等），与 StatusTag 无关，本任务未动；如需对齐 Figma 建议另开规范提案。
- /bi、/monitor 的 Figma 内容区 padding 未取证（43:2 / 65:2），保持默认 32；需 Design 补读后再决定是否纳入紧凑覆盖。
- 监控页使用原生 el-tag（非 StatusTag），语义统一待后续批次。
- 日志详情弹窗 dlg-status 11px 变体为代码历史形态，Figma 详情弹窗节点未复核。

## 执行模式与审阅

execution_mode=STANDARD；作者自测完成，最终独立验收需未参与实现的执行者复核（acceptance）。
