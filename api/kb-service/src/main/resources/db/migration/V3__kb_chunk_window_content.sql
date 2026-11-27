-- Phase 1: kb_chunk 新增前后比例上下文窗口字段 window_content
ALTER TABLE kb_chunk
    ADD COLUMN window_content MEDIUMTEXT NULL COMMENT '前后比例上下文窗口文本' AFTER content;
