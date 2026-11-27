package com.aidemo.api.kb.ingestion.clean;

/**
 * 文档文本清洗过滤器契约（责任链节点）。
 */
public interface TextCleaner {

    String clean(String text);
}
