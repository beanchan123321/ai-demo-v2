-- Phase 1 补充：为 kb_chunk 新增 window_start / window_end 偏移量字段，支持检索命中相邻块时区间去重合并
ALTER TABLE kb_chunk
    ADD COLUMN window_start INT NULL COMMENT 'window_content 在原文中的起始字符偏移' AFTER window_content,
    ADD COLUMN window_end   INT NULL COMMENT 'window_content 在原文中的结束字符偏移' AFTER window_start;
