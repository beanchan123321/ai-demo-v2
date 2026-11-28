---
trigger: model_decision
description: 当任务涉及功能新增、功能删除、模块上线、模块下线、页面/接口/表结构交付或需求口径变化时触发；Use for requirement and product doc sync when features, modules or requirement scopes change.
---

# 需求与产品文档同步强制闭环（SSOT：本文件）

需求文档 V1.0.1（终版）与产品文档 V1.0.1（终版）是全平台唯一需求/产品口径（Notion 01 · 产品与需求 分区，pageId 425c164a-7ba0-8155-946d-fc8979407228 / 425c164a-7ba0-816d-8232-da6ae36976df）。任何功能、模块、需求范围变更必须核对这两份文档；缺核对不得宣称功能交付完成。

## 触发场景（缺一不可核对）

- 新增/删除功能、页面、接口、表结构或服务模块
- 新模块上线（如 kb-service / monitor-service / ai-gateway-service 类新域接入）
- 需求口径、验收标准、角色权限边界变化
- 深度规格落 `docs/prd/` 后发布

## 执行步骤（四步闭环）

1. **核对现状**：fetch 两份 Notion 文档，确认本变更影响的需求条目（REQ/US/ACC/AC）是否已登记；首次接触新域时先扫描代码盘点功能面（页面/Controller/表）。
2. **补登记**：功能新增 → 需求文档补 REQ 条目（编号按序追加，沿用需求描述/来源/优先级/验收入口结构）+ 产品文档补 US/AC 条目与追踪矩阵；功能删除 → 对应条目标注「已下线」并更新版本记录；模块上线 → 两份文档同步扩域（对象范围、模块范围表、页面地图）。
3. **写者边界**：`product_manager` 是两份文档唯一写者；其他单元交付时仅执行「核对 + 缺口上报」，不得直接改写 Notion 需求/产品文档正文；缺口上报记录进本单元交付报告并知会 product_manager。
4. **权限降级**：无 Notion MCP 权限时，必须在交付报告与 `docs/notes/notion-sync/sync.md` 显式记 `NOT_RUN` 待同步（含目标 pageId 与待补条目），严禁静默遗漏。

## 与既有规范的关系

- SPEC-DOCUMENTATION-SYNC-01/02（变更先识别受影响文档）：本规则是其针对需求/产品两份文档的强制触发点。
- SPEC-PRODUCT-REQUIREMENTS-08（需求变更留痕）：本规则扩展其留痕范围至 Notion 两份终版文档。
- `.agent/rules/requirements-standards.md`（Jira + 本地 PRD 双轨）：本规则管的是「变更后回写 Notion 终版」，不改双轨边界。

## 交付自检

- [ ] 两份文档已 fetch 核对（或 NOT_RUN 已留痕）
- [ ] 本变更对应的 REQ/US/ACC/AC 条目已补登记或确认无需变更
- [ ] 版本记录已更新（或变更确属无需升版的小修）
- [ ] 无 Notion 权限场景的 NOT_RUN 已写入 sync.md

