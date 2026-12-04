-- V6: 从数仓目录物理移除等保安全审计语义数据集及其专属刷新登记（ADV-190）。
-- 保留 Doris datahub.dwd_admin_audit_log、SeaTunnel CDC 和 DWD 清洗 SQL。
-- 删除前已核对直接引用：dw_dataset_join=0、dw_published_api=0、data_bi=0、
-- kb_service.ont_data_binding=0、monitor_db.monitor_rule=0；目标分组只有此数据集使用。
-- 本迁移只处理 MySQL data_warehouse 目录元数据，按固定主键 / 数据集 ID / 表名限定，支持重放。

START TRANSACTION;

DELETE FROM `dw_materialized_table`
WHERE `id` = 2026120300000001010
  AND `table_name` = 'dwd_admin_audit_log';

DELETE FROM `dw_dataset_join`
WHERE `dataset_id` = 2026120300000001001
   OR `join_dataset_id` = 2026120300000001001;

DELETE FROM `dw_published_api`
WHERE `dataset_id` = 2026120300000001001;

DELETE FROM `dw_dataset_recommend`
WHERE `dataset_id` = 2026120300000001001;

DELETE FROM `dw_dataset_digest`
WHERE `dataset_id` = 2026120300000001001;

DELETE FROM `dw_dataset_field_meta`
WHERE `dataset_id` = 2026120300000001001;

DELETE FROM `dw_dataset_field`
WHERE `table_id` = 2026120300000001001;

DELETE FROM `dw_dataset_table`
WHERE `id` = 2026120300000001001
  AND `doris_table` = 'dwd_admin_audit_log';

DELETE FROM `dw_dataset_group`
WHERE `id` = 2026120300000001000
  AND NOT EXISTS (
      SELECT 1
      FROM `dw_dataset_table`
      WHERE `group_id` = 2026120300000001000
  );

COMMIT;
