package com.aidemo.api.kb.ingestion.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * kb-service Phase 1 异步摄取与四库配置。
 */
@Data
@Configuration
@EnableAsync
@ConfigurationProperties(prefix = "kb")
public class IngestionProperties {

    private AiGateway aiGateway = new AiGateway();
    private Ingestion ingestion = new Ingestion();
    private Milvus milvus = new Milvus();
    private Es es = new Es();
    private Neo4j neo4j = new Neo4j();

    @Data
    public static class AiGateway {
        private String baseUrl = "http://ai-gateway-service:8093";
        private String embedLogicCode = "embed-default";
        private String extractLogicCode = "extract-json";
        private String wikiLogicCode = "wiki-synthesizer";
    }

    @Data
    public static class Ingestion {
        private int chunkSize = 300;
        private int chunkOverlap = 40;
        private int windowExpandSize = 300;
        private int kgMergeChunks = 3;
    }

    @Data
    public static class Milvus {
        private boolean enabled = true;
        private String uri = "http://localhost:19530";
        private String token = "";
        private String collection = "kb_chunk_vec";
        private int dimension = 1024;
    }

    @Data
    public static class Es {
        private boolean enabled = true;
        private String uris = "http://localhost:9200";
        private String username = "elastic";
        private String password = "";
        private String chunkIndex = "kb_chunk_idx";
        private String aliasIndex = "kg_entity_alias_idx";
        private String wikiIndex = "kb_wiki_idx";
    }

    @Data
    public static class Neo4j {
        private boolean enabled = true;
        private String uri = "bolt://localhost:7687";
        private String username = "neo4j";
        private String password = "";
    }
}
