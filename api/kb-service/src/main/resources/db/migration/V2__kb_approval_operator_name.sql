-- 为审批记录表补充操作人名称，便于审计展示
ALTER TABLE kb_approval_record
  ADD COLUMN operator_name VARCHAR(128) NULL COMMENT '操作人名称' AFTER operator_id;
