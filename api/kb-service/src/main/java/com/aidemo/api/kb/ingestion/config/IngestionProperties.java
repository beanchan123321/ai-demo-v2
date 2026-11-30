package com.aidemo.api.kb.ingestion.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * kb-service Phase 1 异步摄取与四库配置。
 */
// S9438 局部抑制：@Data 生成 setter 供 Spring @ConfigurationProperties 绑定，字段构造后仍会被赋值，
// 加 final 会破坏属性绑定；Sonar 未识别 Lombok 生成方法。
@SuppressWarnings("java:S9438")
@Data
@Configuration
@EnableAsync
@EnableScheduling
@ConfigurationProperties(prefix = "kb")
public class IngestionProperties {

    private AiGateway aiGateway = new AiGateway();
    private Ingestion ingestion = new Ingestion();
    private Retrieval retrieval = new Retrieval();
    private Milvus milvus = new Milvus();
    private Es es = new Es();
    private Neo4j neo4j = new Neo4j();

    @SuppressWarnings("java:S9438")
    @Data
    public static class AiGateway {
        private String baseUrl = "http://ai-gateway-service:8093";
        private String embedLogicCode = "embed-default";
        private String extractLogicCode = "extract-json";
        private String wikiLogicCode = "wiki-synthesizer";
        private String intentFastLogicCode = "intent-fast";
        private String intentRouterLogicCode = "intent-router";
        private String rerankLogicCode = "rerank-default";
        private String chatFastLogicCode = "chat-fast";
        private String chatStrongLogicCode = "chat-strong";
    }

    @SuppressWarnings("java:S9438")
    @Data
    public static class Retrieval {
        private double wikiHitThreshold = 0.78;
        private int rerankMinCandidates = 5;
        private double rerankAmbiguityGap = 0.03;
        private int rrfK = 60;
        private int vectorTopK = 10;
        private int bm25TopK = 10;
        private int finalTopK = 5;
    }

    @SuppressWarnings("java:S9438")
    @Data
    public static class Ingestion {
        private int chunkSize = 300;
        private int chunkOverlap = 40;
        private int windowExpandSize = 300;
        private int kgMergeChunks = 3;
    }

    @SuppressWarnings("java:S9438")
    @Data
    public static class Milvus {
        private boolean enabled = true;
        private String uri = "http://localhost:19530";
        private String token = "";
        private String collection = "kb_chunk_vec";
        private int dimension = 1024;
    }

    @SuppressWarnings("java:S9438")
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

    @SuppressWarnings("java:S9438")
    @Data
    public static class Neo4j {
        private boolean enabled = true;
        private String uri = "bolt://localhost:7687";
        private String username = "neo4j";
        private String password = "";
    }
}
