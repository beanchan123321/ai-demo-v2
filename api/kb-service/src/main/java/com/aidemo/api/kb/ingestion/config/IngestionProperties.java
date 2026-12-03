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
    private Parser parser = new Parser();
    private Chunk chunk = new Chunk();
    private Retrieval retrieval = new Retrieval();
    private Cache cache = new Cache();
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
        private int maxPromptPassages = 8;
        private double rerankThreshold = 0.35;
        private double mmrLambda = 0.70;
        private double ambiguityEntropyThreshold = 1.45;
        private long tierTimeoutMs = 3000L;
    }

    @SuppressWarnings("java:S9438")
    @Data
    public static class Cache {
        private boolean enabled = false;
        private long ttlSeconds = 300L;
        private int maxEntries = 1000;
    }

    @SuppressWarnings("java:S9438")
    @Data
    public static class Ingestion {
        private int chunkSize = 300;
        private int chunkOverlap = 40;
        private int windowExpandSize = 300;
        private int kgMergeChunks = 3;
    }

    public enum ParserMode {
        LOCAL_ONLY,
        EXTERNAL_OCR,
        VLM_FALLBACK
    }

    public enum ChunkStrategy {
        MARKDOWN_STRUCTURE,
        WINDOW_FALLBACK
    }

    @SuppressWarnings("java:S9438")
    @Data
    public static class Parser {
        private ParserMode mode = ParserMode.LOCAL_ONLY;
        private String externalUrl = "";
        private long timeoutMs = 30000L;
        private int pdfMinCharsPerPage = 80;
        private String vlmLogicCode = "chat-strong";
    }

    @SuppressWarnings("java:S9438")
    @Data
    public static class Chunk {
        private ChunkStrategy strategy = ChunkStrategy.MARKDOWN_STRUCTURE;
        private boolean injectBreadcrumb = true;
        private boolean preserveTableHeader = true;
    }

    @SuppressWarnings("java:S9438")
    @Data
    public static class Milvus {
        private boolean enabled = true;
        private String uri = "http://localhost:19530";
        private String token = "";
        private String collection = "kb_chunk_vec";
        private int dimension = 1024;
        private String activeModelVersion = "v1";
        private boolean strictModelVersionGuard = true;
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
