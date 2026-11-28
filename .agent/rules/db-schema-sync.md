---
trigger: glob
globs: "ops/mysql/**/*.sql, ops/doris/**/*.sql, **/*Mapper*.xml, api/*/src/main/resources/db/migration/**/*.sql, docs/architecture/data/**, docs/data/**"
description: 数据库结构变更触发：DDL 落盘、数据字典、ER 图、Notion 索引四步硬闭环。数据库 Schema、Mapper、数据字典或 ER 图相关文件变化时强制执行。
---

# 数据库变更四步硬闭环（SSOT：本文件）

适用范围：任何涉及数据库结构（表/列/索引/库）新增、修改、删除的任务；admin 平台库 sys_user、日志库 sys_user_log、监控库 monitor_db、知识库 kb_service、AI 网关库 ai_gateway、数仓 data_warehouse、BI data_bi 均适用。缺任何一步不得宣称数据库变更完成。

## 步骤 1：DDL 与注释完备

- 新增/修改表必须落盘到 `ops/mysql/init/`（全新结构）或 `ops/mysql/migration/`（增量迁移）。
- 表名和核心字段必须带 `COMMENT`；库名与注释以运行库 `information_schema` 为准（可先导出核对）。
- 微服务专用库必须以独立 MySQL Schema 存在，不允许并入其他库共享表。

## 步骤 2：同步数据字典

- 更新 `docs/architecture/data/DICTIONARY.md`（全项目唯一数据字典正文 SSOT）。
- 优先通过已连接的 MySQL MCP 或 `scripts/gen-dict-md.ps1` 核对 `information_schema`；离线时按本次 DDL 增量更新表清单、列定义、逻辑外键关系与版本记录。
- 新增分域需按「admin / monitor_db / kb_service / ai_gateway / data_warehouse / data_bi」结构维护。
- 历史归档 `docs/data/DATA-DICTIONARY.md` 不再平行维护。

## 步骤 3：同步 ER 关系图

- 更新 `docs/diagrams/db-er.drawio`（推荐使用 Draw.io MCP 或 `.agent/skills/drawio-skill/scripts/sqlerd.py` + `autolayout.py` 生成）。
- 必须显式补全逻辑外键连线（跨库/无物理 FK 约束的关联，如 `user_id` / `role_id` / `dept_id` / `kb_id` / `category_id` 等）。
- 按 `monitor_db / kb_service / ai_gateway / data_warehouse / data_bi / admin` 分域布局，节点清晰无重叠。
- 在 `docs/architecture/data/DICTIONARY.md` 对应分域维护轻量 Mermaid `erDiagram` 概览。

## 步骤 4：同步 Notion 索引

- 按 `docs/guides/notion-sync-guide.md` 更新 `docs/notes/notion-sync/files.json`。
- 调用 Notion MCP 更新项目中心的数据字典与 ER 图索引行（只更新版本、表数与仓库路径，不复制正文）。
- 若当前会话无 Notion MCP 权限，必须在交付报告与 `docs/notes/notion-sync/sync.md` 显式记为 `NOT_RUN` 待同步，严禁静默遗漏。

## 交付自检

- [ ] 四步全部完成或 NOT_RUN 已记录
- [ ] 数据字典版本号与日期同步更新
- [ ] ER 图表数、FK 连线数与数据字典一致
- [ ] Notion 索引行状态写入 files.json / sync.md
