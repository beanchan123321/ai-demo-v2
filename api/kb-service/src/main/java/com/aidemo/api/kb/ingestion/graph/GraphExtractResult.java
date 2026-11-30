package com.aidemo.api.kb.ingestion.graph;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * 大模型结构化抽取的知识图谱实体与关系 DTO。
 */
// S9438 局部抑制：@Data 生成 setter 供 Jackson 反序列化 LLM JSON 输出赋值，字段加 final 会破坏绑定；
// Sonar 未识别 Lombok 生成方法。
@SuppressWarnings("java:S9438")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class GraphExtractResult {

    private List<EntityItem> entities = List.of();
    private List<RelationItem> relations = List.of();

    @SuppressWarnings("java:S9438")
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class EntityItem {
        private String name;
        private String classCode;
        private List<String> aliases = List.of();
        private Map<String, Object> properties = Map.of();
    }

    @SuppressWarnings("java:S9438")
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RelationItem {
        private String sourceName;
        private String relationCode;
        private String targetName;
    }
}
