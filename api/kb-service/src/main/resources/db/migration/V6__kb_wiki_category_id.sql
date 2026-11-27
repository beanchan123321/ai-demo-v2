-- Phase 2 补充：kb_wiki_page 新增 category_id 支持前置过滤
ALTER TABLE kb_wiki_page
    ADD COLUMN category_id BIGINT NULL COMMENT '所属分类ID(用于前置过滤)' AFTER kb_id;
