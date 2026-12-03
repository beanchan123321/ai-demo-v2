package com.aidemo.api.kb.ingestion.parser;

/**
 * 多格式文档解析器接口，统一输出标准 Markdown。
 */
public interface DocumentParser {

    /**
     * 判断当前解析器是否支持该文件扩展名与上下文。
     */
    boolean supports(String ext, ParseContext ctx);

    /**
     * 将原始文件字节解析为标准 Markdown 文档。
     */
    ParsedDocument parse(byte[] bytes, ParseContext ctx);

    /**
     * 解析器优先级，数值越小越优先匹配。
     */
    default int order() {
        return 100;
    }
}
