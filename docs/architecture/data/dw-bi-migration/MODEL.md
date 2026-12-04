---
task: dw-bi-migration
status: APPROVED
version: 1.0.0
date: 2026-11-22
owner: data_engineer
来源: V1 生产库 DDL 迁移基线（2026-11-22），非在线导出
---

# 数据仓与 BI 域分层建模与血缘（dw-bi-migration）

本文登记 V1 生产库 data_warehouse / data_bi 两库 29 张元数据表的分层归属与血缘，作为 v2 Doris/SeaTunnel 技术沿用（Bean 2026-11-22 指令）的建模基线。列级定义见 [DICTIONARY.md](../DICTIONARY.md)「数据仓与 BI 域字典」章节；同步链路见 [SYNC.md](SYNC.md)；指标口径见 [METRIC.md](METRIC.md)。

## 1. 分层归属

四层口径遵循 SPEC-DATA-WAREHOUSE-01：贴源层（ods）禁止直接供前端图表查询。

| 层 | 存储 | 表 | 说明 |
|---|---|---|---|
| ods 贴源层 | Doris datahub 库 | 业务源表同名 *_cdc_data（UNIQUE KEY 模型）及 `cdc_user_operation_log` | SeaTunnel CDC 产物，表清单随源库同步作业登记，不在本字典逐表展开 |
| dwd/dws | Doris | `dwd_admin_audit_log`（DUPLICATE KEY，按 `event_time` 按天动态分区 185 天，只读隔离） | 2026-12-03 起从 `cdc_user_operation_log` 过滤 `is_audit=1` 清洗派生，替代原 MySQL `admin_audit_log` 双写；ADV-190 移除 MySQL data_warehouse 目录中的语义数据集及专属刷新登记，Doris DWD、CDC 与清洗链路保留 |
| mat/ads 应用物化层 | Doris | mat_* 物化表（如 mat_meeting_info / mat_meeting_participant_info / mat_meeting_board_detail 等） | 刷新 SQL 登记于 MySQL data_warehouse.dw_materialized_table.refresh_sql，定时 INSERT...SELECT 重灌 |
| 元数据/配置层 | MySQL | data_warehouse 13 张 dw_* 表 + data_bi 16 张 bi_* 表 | 本字典登记对象；不含业务明细数据 |

## 2. 现状数据流（血缘主线）

~~~
MySQL 业务库（sys_user / 设备 / 会议 / 巡检等）
  --SeaTunnel CDC（MySQL binlog → Doris，UNIQUE KEY *_cdc_data）-->
Doris ods：{源表}_cdc_data
  --dw_materialized_table.refresh_sql 定时 INSERT...SELECT-->
Doris mat_* 物化表
  --dw_dataset_table.doris_table 绑定（doris_sync=1）-->
数据集层（dw_dataset_table + dw_dataset_field 字段元数据）
  --bi_chart_view.x_axis/y_axis 绑定 + bi_panel_group 画布组合-->
BI 大屏（bi_panel_published 发布冻结版）/ 首页驾驶舱 / 会议看板
~~~

补充支线：

1. db 型直连数据集：dw_dataset_table（type=db）经 dw_datasource 直连 MySQL/Doris 取数，不落 Doris；沿用 SPEC-DATA-WAREHOUSE-01 禁直连复杂实时 JOIN 红线，新增分析优先走物化链路。
2. 对外出口：dw_dataset_table → dw_published_api（api_code 唯一，token 摘要存储）；BI 分享出口：bi_panel_group → bi_panel_link（token 唯一）。
3. AI 数据智能：dw_dataset_table → dw_dataset_digest / dw_dataset_field_meta / dw_dataset_recommend（按数据集挂接）。
4. 多表关联：dw_dataset_join 以 dataset_id（左）/ join_dataset_id（右）成对登记。

## 3. 元数据表血缘（逻辑外键主链）

| 层级 | 表 | 上游 | 关系 |
|---|---|---|---|
| 数据源 | dw_datasource | — | 根节点 |
| 组织 | dw_dataset_group | dw_dataset_group.pid（自树） | 分组树 |
| 数据集 | dw_dataset_table | dw_datasource.id；dw_dataset_group.id | N:1 |
| 字段 | dw_dataset_field | dw_dataset_table.id | 1:N |
| 字段扩展 | dw_dataset_field_meta | dw_dataset_table.id | 1:N |
| AI 元数据 | dw_dataset_digest / dw_dataset_recommend | dw_dataset_table.id | 1:1 |
| 关联 | dw_dataset_join | dw_dataset_table.id（左/右两个方向） | N:N 展开 |
| 物化配置 | dw_materialized_table | Doris ods/mat 表（refresh_sql 内引用，弱引用） | 1 物化表 : 1 配置行 |
| 物化绑定 | dw_dataset_table.doris_table | dw_materialized_table.table_name / Doris mat_* | 按名弱绑定 |
| 同步任务 | dw_sync_task | dw_datasource.id（源） | N:1 |
| 同步执行 | dw_seatunnel_job | SeaTunnel 引擎（job_id 外部标识） | 执行日志，无库内父表 |
| 重启批次 | dw_sync_restart_batch | dw_sync_task.id（active_task_id，可空） | 批次进度 |
| 发布 API | dw_published_api | dw_dataset_table.id | N:1 |
| 大屏 | bi_panel_group | — | 根节点（自树 pid） |
| 图表 | bi_chart_view | bi_panel_group.id；dw_dataset_table.id（table_id，跨库） | 画布 1:N；数据绑定可空 |
| 画布组件 | bi_panel_design / bi_panel_filter | bi_panel_group.id | 1:N |
| 发布/分享 | bi_panel_published / bi_panel_link | bi_panel_group.id | 1:1 |
| 发布授权 | bi_panel_publish_user / bi_panel_publish_target / bi_panel_share | bi_panel_group.id + sys_user/sys_role（多态 target） | 1:N |
| 首页作用域 | bi_panel_home_scope | bi_panel_group.id + sys_user/sys_role_group（多态 scope） | 作用域唯一 |
| 权限 | bi_row_permission / bi_field_permission | dw_dataset_table.id（跨库）+ sys_user/sys_role（多态） | 1:N |
| 看板配置 | bi_meeting_board_setting | dw_dataset_table.id（month/day_dataset_id，跨库可空） | 键值配置 |
| 收藏/模板 | bi_user_favorite / bi_template_usage / bi_panel_template | sys_user.id；bi_panel_group.id；bi_panel_template.id（多态/弱引用） | 1:N |

## 4. 分区与分桶策略

1. ods *_cdc_data：UNIQUE KEY(源表主键) + merge-on-write，主键幂等 upsert，DELETE 随 binlog 同步；不按时间分区（全量重灌语义下分区收益有限），表级生命周期由重灌护栏管理。
2. mat_* 物化表：按时间列范围分区配动态淘汰（SPEC-DATA-WAREHOUSE-03）；分桶键选高基数高频聚合列，禁用枚举状态列；刷新 SQL 为 INSERT...SELECT 整表重灌，改表新列必须放 SELECT 末尾（schema 同步按位置追加，否则错位）。
3. MySQL 元数据表：不做分区；删除走逻辑删除列（deleted）或清理四步流程（备份/可复刻脚本/引用检查/计数核对，SPEC-DATA-WAREHOUSE-10）。

## 5. 指标口径框架

指标以「原子指标 + 时间周期 + 修饰词」三元组登记（SPEC-DATA-WAREHOUSE-04），同指标全站唯一数据集或计算 SQL；BI 数据集命名约定与登记模板见 [METRIC.md](METRIC.md)。质量探针（完整性/及时性/唯一性/有效性）随作业登记，异常阻断下游刷新（SPEC-DATA-WAREHOUSE-05）。

## 6. 模型演进与登记纪律

1. 模型变更先改字典（DICTIONARY.md 静态维护段）再改实现（SPEC-DATA-WAREHOUSE-14）。
2. data_warehouse / data_bi 两库无 FOREIGN KEY，跨表一致性由服务层与逻辑外键校验保障；v2 运行库接入后按 SPEC-DATA-DICTIONARY-03 复跑孤儿校验。
3. 4 张旧表 bi_datasource / bi_dataset_group / bi_dataset_table / bi_dataset_field 已随 20261113 A2 清理删除，数据事实源在 data_warehouse.dw_*，禁止重建。

