-- 空间级 RAG 策略配置字段（严禁在此存储任何模型 API Key）
ALTER TABLE kb_base
  ADD COLUMN rag_chunk_size INT NOT NULL DEFAULT 300 COMMENT '默认切块大小(字符)' AFTER auto_publish_wiki,
  ADD COLUMN rag_chunk_overlap INT NOT NULL DEFAULT 40 COMMENT '切块重叠长度' AFTER rag_chunk_size,
  ADD COLUMN rag_top_k INT NOT NULL DEFAULT 5 COMMENT '检索返回 TopK' AFTER rag_chunk_overlap,
  ADD COLUMN rag_vector_weight DECIMAL(4,2) NOT NULL DEFAULT 0.60 COMMENT '向量召回权重' AFTER rag_top_k,
  ADD COLUMN rag_bm25_weight DECIMAL(4,2) NOT NULL DEFAULT 0.40 COMMENT 'BM25 召回权重' AFTER rag_vector_weight,
  ADD COLUMN rag_rerank_enabled TINYINT(1) NOT NULL DEFAULT 1 COMMENT '是否开启 Rerank 精排' AFTER rag_bm25_weight,
  ADD COLUMN rag_rerank_threshold DECIMAL(4,2) NOT NULL DEFAULT 0.35 COMMENT 'Rerank 最小阈值' AFTER rag_rerank_enabled,
  ADD COLUMN rag_model_logic_code VARCHAR(64) NULL DEFAULT 'chat-fast' COMMENT '关联 AI 网关逻辑模型别名' AFTER rag_rerank_threshold;
