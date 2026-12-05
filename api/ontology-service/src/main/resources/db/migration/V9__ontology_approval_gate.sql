-- =====================================================================
-- V9__ontology_approval_gate.sql
-- B6-6 / G12：本体类审批状态从展示字段变为运行时门禁。
-- 存量登记：B5 审计时已经在用的本体类（有数据绑定或动作）统一登记为 APPROVED，
--           表示"上线基线已批准"；未使用的类与后续新建类保持 DRAFT，须走审批流转。
-- 幂等：只更新 approval_status = 'DRAFT' 的行，重复执行无副作用。
-- =====================================================================
SET NAMES utf8mb4;

UPDATE `ont_class` c
SET c.`approval_status` = 'APPROVED',
    c.`updated_at` = CURRENT_TIMESTAMP(3)
WHERE c.`deleted` = 0
  AND c.`approval_status` = 'DRAFT'
  AND (
    EXISTS (
      SELECT 1 FROM `ont_data_binding` b WHERE b.`class_id` = c.`id`
    )
    OR EXISTS (
      SELECT 1 FROM `ont_action` a WHERE a.`class_id` = c.`id`
    )
  );
