package com.aidemo.api.kb.ingestion.graph;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * 大模型结构化抽取的知识图谱实体与关系 DTO。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class GraphExtractResult {

    private List<EntityItem> entities = List.of();
    private List<RelationItem> relations = List.of();

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class EntityItem {
        private String name;
        private String classCode;
        private List<String> aliases = List.of();
        private Map<String, Object> properties = Map.of();
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RelationItem {
        private String sourceName;
        private String relationCode;
        private String targetName;
    }
}
