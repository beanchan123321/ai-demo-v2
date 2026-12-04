# ADV-190 · 物理移除等保安全审计语义数据集 · 任务上下文

## 目标

按 Bean 明确指令「不用备份，直接清理」，物理移除数仓目录中的语义数据集「等保安全审计日志（`dwd_admin_audit_log`，数据集 ID `2026120300000001001`）」及其专属刷新登记，并清理只为该数据集服务的后端查询与前端页面。

## 关键决定

- 不生成备份，直接物理删除；删除通过幂等 Flyway `V6__20261204_remove_audit_log_dataset.sql` 固化，便于其他环境一致执行。
- 仅移除 MySQL `data_warehouse` 目录元数据与专用查询代码；Doris `datahub.dwd_admin_audit_log`、`user_operation_log`、SeaTunnel CDC 与 DWD 清洗 SQL 全部保留。
- `AccessAuditLog*` 属访问审计能力，与本次目标无关，保留。
- Jira 层级保持 Epic `ADV-86` → Story `ADV-188` → Task `ADV-190`，Bean 已确认「保留现状」。
- 不与 ADV-189 串行；其他工作区改动（ADV-181/182/189）不纳入本次交付，也不回滚。

## 删除范围

| 类别 | 对象 |
| --- | --- |
| 目录元数据 | `dw_dataset_table` 2026120300000001001、`dw_dataset_field`、`dw_dataset_field_meta`、`dw_dataset_digest`、`dw_dataset_recommend`、`dw_dataset_join`、`dw_published_api`、空分组 2026120300000001000、刷新登记 `dw_materialized_table` 2026120300000001010 |
| 后端 | `AuditLogDatasetController`、`AuditLogDatasetService`、`AuditLogDatasetServiceImpl`、`AuditLogPageQuery`、`AuditLogRecordVO`、`AuditLogDatasetServiceImplTest` |
| 前端 | `web/apps/admin-log/src/pages/SecurityAuditLog.vue`、`log/security-audit` 路由、`/warehouse/audit-logs/*` API 包装 |
| 文档 | `DICTIONARY.md`（dict-v1.2.3-20261204）、`MODEL.md`、Notion 02 索引台账 |

## 运行库事实（2026-12-04）

- 目标数据集、字段、字段元数据、摘要、推荐、关联、发布 API、刷新登记、专属分组计数均为 0。
- 活跃数据集 21 条。
- `data_bi.bi_chart_view`、`data_bi.bi_panel_filter`、`kb_service.ont_data_binding`、`monitor_db.monitor_rule` 对目标数据集引用均为 0。
- `flyway_schema_history_data_warehouse` 当前登记 V1–V5，V6 尚未执行；服务下次启动应用该幂等迁移。
- `db-er.drawio` 不含该语义数据集节点，保持不变。

## 限制与待办

- V6 未在本地执行，不能宣称已由 Flyway 应用；迁移本身按固定主键与数据集 ID 限定，可重放。
- 独立验收尚未由作者之外的角色完成，最终状态保持 NEEDS_REVIEW。
