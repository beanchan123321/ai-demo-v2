---
trigger: model_decision
description: 当任务涉及服务模块上线/下线、新模块新建、服务级架构变更（边界/接口契约/技术栈/部署形态）或架构图变更时触发；Use for per-service tech architecture doc sync when modules launch or service-level architecture changes.
---

# 技术架构文档同步强制闭环（SSOT：本文件）

服务级技术开发文档（Notion「02 · 架构与决策」分区）与仓库架构交付（docs/architecture/<task>/ 的 CURRENT/ADR/API/DATA/PERFORMANCE）共同构成服务级技术架构口径；系统级架构与部署拓扑由 docs/standards/architecture/ 与 docs/diagrams/ 承载。任何服务模块上线、下线或服务级架构变更必须核对并同步这两层；缺核对不得宣称架构交付完成。

## 触发场景（缺一不可核对）

- 新服务模块上线/下线（如 kb-service / monitor-service / ai-gateway-service 类新域接入或退役）
- 服务级架构变更：模块边界、接口契约、技术栈、中间件依赖、部署形态变化
- 新模块立项（新建连库/无库微服务）或模块合并拆分
- 系统架构图 / 部署拓扑 / ER 图变更

## 执行步骤（四步闭环）

1. **核对现状**：fetch Notion「02 · 架构与决策」（pageId 41ec164a-7ba0-81b6-8f0a-f0e5d9c5a798）确认本变更对应的服务级技术开发文档是否已登记；首次接触新模块先扫描代码盘点（包结构/Controller/表/配置/端口）。
2. **补登记**：新模块上线 → 在 02 分区创建 `<日期> <module> 技术开发文档`（结构沿用 2026-11-21 admin-api 基准：文档性质/准确性基准/技术栈要点/包结构/接口/数据/配置/部署/技术指标/版本记录），并把该服务的写者归属登记到技术文档索引；架构变更 → 对应服务文档升版 + 版本记录行。
3. **仓库同步**：架构交付同步落 `docs/architecture/<task>/CURRENT.md` 与 `ADR.md`（solution_architect 唯一写者），重大选型/拆分/中间件变更必须有 ADR 批准记录；系统架构图变更走 docs/diagrams/ 并遵守 db-schema-sync 四步闭环（数据库相关时）。
4. **权限降级**：无 Notion MCP 权限时，在交付报告与 `docs/notes/notion-sync/sync.md` 记 `NOT_RUN` 待同步（含目标分区与待建页面名），严禁静默遗漏。

## 写者边界

- Notion 02 分区服务级技术开发文档：`solution_architect` 唯一写者；其他单元只核对上报缺口，不得改写正文。
- 仓库 `docs/architecture/<task>/`：solution_architect 唯一写者（SPEC-SYSTEM-ARCHITECTURE 既有口径）。
- `tech_writer` 维护 02 分区导航页链接与同步台账，不改写服务文档正文。

## 与既有规范的关系

- SPEC-SYSTEM-ARCHITECTURE-01（记录真实多模块现状）：本规则扩展其交付面到 Notion 服务级文档。
- SPEC-DOCUMENTATION-SYNC-01/02：本规则是「技术架构层文档」的强制触发点，与 requirements-product-sync（需求/产品层）互补。
- `.agent/rules/db-schema-sync.md`：数据库相关变更仍走数据库四步闭环，本规则不替代。

## 交付自检

- [ ] 02 分区对应服务文档已 fetch 核对（或 NOT_RUN 已留痕）
- [ ] 新模块已建技术开发文档 / 架构变更已升版，写者归属已登记
- [ ] 仓库架构交付（CURRENT/ADR）已更新且与 Notion 口径一致
- [ ] 无 Notion 权限场景的 NOT_RUN 已写入 sync.md
