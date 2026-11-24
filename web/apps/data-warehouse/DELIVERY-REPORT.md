# ADV-110 交付报告 — 数据仓库四页面按 Figma 重构

- 任务：ADV-110（id 3st1jtGm92f55eKo，类型 任务 FHBxTbRR，父单 vue_developer 大型工作，受托人 BeanChan）
- 单元：vue_developer；执行模式 STANDARD；作者 Codex（vue_developer）
- 项目定位锚点：本产出服务「数据治理 + 数据分析」能力（数据源/数据集/同步/物化表管理）。
- Git 授权依据：Bean 已批准本地 add/commit（本次未授权 push/merge）。

## 1. 变更文件（写域内）

- src/api/warehouse.js — 补 createSyncTask/updateSyncTask/createDataset/createMaterialized/updateMaterialized；testDatasource/getDatasetDetail silent 降级
- src/pages/DatasourceList.vue — 按 Figma 63:2 / 80:814 重写
- src/pages/DatasetList.vue — 按 Figma 64:2 / 81:1048 重写
- src/pages/SyncTaskList.vue — 按 Figma 60:2 / 78:804 重写（本会话补 .dw-page gap 与 eslint 修复）
- src/pages/MaterializedList.vue — 按 Figma 62:2 / 79:443 重写
- src/routes.js — 数据源/数据集/数据同步/物化表四路由
- DELIVERY-REPORT.md — 本报告

写域外未改动：shared/、shell/、mock/、构建配置及其他应用均未触碰。

## 2. Figma 节点映射与实现对照

| Figma 节点 | 页面 | 关键实现 |
|---|---|---|
| 60:2 / 78:804 | 数据同步 + 新建同步任务弹窗 | FilterBar（关键词+状态）+ 表格 9 列 + 编辑/删除；弹窗 200 字计数、源数据源/源表级联、目标表自动填充提示、CDC/定时批量 radio-button |
| 63:2 / 80:814 | 数据源 + 新增数据源弹窗 | FilterBar（类型 120 + 关键词 220）、表格 7 列、操作列 450（编辑/引用关系/复制/测试/数据表/删除）；800px 弹窗含类型 radio-button 图标、连接方式 主机名/JDBC、高级配置 collapse、footer 测试连接+取消/确定 |
| 64:2 / 81:1048 | 数据集 + 新建数据集弹窗 | 左 240px 分组面板（全部数据集/分组/Plus）+ 右列筛选与表格、操作 480（预览/发布接口/字段/引用关系/AI 智能/编辑/删除）；800px 弹窗含分组 allow-create、TABLE/SQL/API 类型、SQL 类型或编辑态显示查询 SQL |
| 62:2 / 79:443 | 物化表 + 新增物化表弹窗 | 无筛选卡（flush 布局）、刷新全部 confirm 循环、启用 switch 读回；800px 弹窗含表名正则校验、刷新顺序/间隔默认值、启用 switch、刷新 SQL TextEncoder 字节计数与帮助文案 |

不支持的行操作（引用关系/数据表/AI 智能/发布接口/字段等后端未提供）统一 ElMessage.info 提示，不冒充已接通。

## 3. 实测几何（1920x1080，Playwright 截图）

- sidebar 248（Figma 248）一致
- Filter 卡 → 表格卡间距 16 一致；物化表表格卡 y=88 flush 一致
- 数据集右列 x≈540（面板 240 + 16 gap）与 Figma 一致
- 共享壳层偏差（读域外，只报告）：topbar 64（Figma 56）、.page-shell 左右 padding 32（Figma 24，上 24 一致）、FilterBar 高 68（Figma 66）。属 shared/shell，不在本任务写域。

## 4. 保留与新增的行为

- 竞态安全：useTablePage 序号守卫；加载 skeleton / EmptyState / 错误 toast / 分页 total,sizes,prev,pager,next,jumper
- 弹窗：编辑回填、dirty 关闭 confirm、提交防重（submitting）、创建成功后刷新列表
- 删除均 confirm；同步/物化删除因 mock 无 delete 端点以 updateX(id,{deleted:true}) 兜底（见缺口）
- 物化启用 switch 立即 updateMaterialized(id,{enabled}) 并按返回读回状态
- 物化分页仅在 total > pageSize 时渲染（对齐 Figma 无分页样式）
- 数据源测试连接 silent 失败兜底提示；数据集预览 drawer 走 getDatasetDetail silent 兜底

## 5. 验证证据

命令均在 web/ 下执行，退出码 0：

- node node_modules/eslint/bin/eslint.js apps/data-warehouse/src --max-warnings 0 → exit 0（0 警告 0 错误）
- npm run build -w @web/data-warehouse → exit 0（3.6s，1760 modules）。注意：Module Federation DTS 插件对 expose 的 .vue 文件报 TS6054/TYPE-001 警告（插件不支持 .vue 扩展名收集），属既有基础设施噪音，不影响构建产物与退出码。
- 真实页面检查：dev:dw（localhost:3004/micro/data-warehouse/）+ shell 3000，Playwright 登录后 4 页面 + 4 弹窗截图，见 .artifacts（相对 web/）：.artifacts/agent-system/ADV-110/dw-pages/*.png
- 截图脚本：web/.artifacts/agent-system/ADV-110/capture-dw.mjs（1920x1080）
- 捕获脚本脚本以 Escape 关闭弹窗，dirty confirm 可能保持弹窗开启，不影响截图有效性（截图在关闭前完成）。

未运行：单元/组件测试（应用无测试脚本，未编造）、typecheck（应用无 tsconfig/typecheck 脚本）、集成测试（见 mock 缺口）。

## 6. Mock 缺口（不得据此报集成通过）

- web/mock/vite-plugin-mock.js 仅实现 GET page/list 与 sync/materialized 的 start/stop/restart/refresh；create/update/delete/test/detail 返回 404，弹窗提交会停留并报错 toast。
- mock 字段缺：datasource.description；dataset.datasetType（有 owner/sqlText）；syncTask.enabled/syncedRows；materialized.refreshOrder/description/enabled/intervalSeconds/refreshSql → 对应列/默认值以 - 或缺省渲染。
- 同步/物化删除用 updateX(id,{deleted:true}) 兜底，mock 未实现 update 也不会生效。
- 数据集分组筛选 groupName mock 忽略。
- 物化「刷新全部」为前端 confirm 后循环 refreshMaterialized，mock 可返回成功。

## 7. 未覆盖项与后续

- 独立验收未做（作者不得自签）：需 AI Test / Acceptance 未参与实现者复测真实页面与截图。
- 集成联调需后端补齐写端点与 mock/真实字段后再验证，当前不判集成通过。
- 共享壳层 topbar/padding/FilterBar 高度偏差建议由 shell 写域单元统一对齐 Figma 56/24/66，另行提单。
- lint 规则全量通过，未降级任何规则。

## 8. Git 落库说明

- 本次本地提交 e839584 仅含上述 7 个写域文件（Bean 已授权本地 add/commit，未授权 push/merge）。
- web/ 目录此前整体未入库：本应用的脚手架文件（package.json、vite.config.js、tsconfig.json、index.html、App.vue、main-standalone.js、web 根配置、packages/、mock/、shell/ 等）不在本任务写域，仍保持未跟踪，由对应写域单元收尾入库；单独 checkout 本次提交无法直接构建本应用，属预期。
- 截图与脚本产物在 web/.artifacts/agent-system/ADV-110/，被根 .gitignore 忽略，留作本地验收证据。
