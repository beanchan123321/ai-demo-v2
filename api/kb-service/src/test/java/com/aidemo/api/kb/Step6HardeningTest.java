package com.aidemo.api.kb;

import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import com.aidemo.api.kb.chat.service.KbChatService;
import com.aidemo.api.kb.common.util.AiResultJsonCleaner;
import com.aidemo.api.kb.ingestion.graph.GraphExtractResult;
import com.aidemo.api.kb.ingestion.pipeline.KbIngestionOrchestrator;
import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import com.aidemo.api.kb.retrieval.security.CypherSecurityValidator;
import com.aidemo.api.kb.retrieval.store.HybridRetrievalStoreClient;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Step6HardeningTest {

    @Test
    void b6_1_pendingClarifyDeterministicallyResolvesOrdinalAndTopicSelection() throws Exception {
        KbChatService chatService = new KbChatService(null, null);
        Method save = KbChatService.class.getDeclaredMethod(
                "savePendingClarify", long.class, Long.class, String.class, List.class);
        Method consume = KbChatService.class.getDeclaredMethod(
                "consumePendingClarifyIfMatched", long.class, Long.class, String.class);
        save.setAccessible(true);
        consume.setAccessible(true);

        List<String> topics = List.of("一级网络安全预案", "二级网络安全预案", "华为 S5700-28P");
        save.invoke(chatService, 1L, 100L, "应急响应时限是多少", topics);
        assertEquals("应急响应时限是多少 二级网络安全预案", consume.invoke(chatService, 1L, 100L, "第二个"));
        // 消费一次后已清理，避免串轮
        assertNull(consume.invoke(chatService, 1L, 100L, "第二个"));

        save.invoke(chatService, 1L, 101L, "交换机排查", topics);
        assertEquals("交换机排查 华为 S5700-28P", consume.invoke(chatService, 1L, 101L, "S5700-28P"));

        save.invoke(chatService, 1L, 102L, "应急响应时限是多少", topics);
        assertNull(consume.invoke(chatService, 1L, 102L, "今天天气不错，顺便问下年假几天"));
    }

    @Test
    void b6_2_aiResultJsonCleanerHandlesFencesExplanationsAndTrailingCommas() {
        String dirty = """
                好的，解析结果如下：
                ```json
                {
                  "intent": "COMPLEX_QA",
                  "entities": ["S5700-28P", "ERR_409",],
                }
                ```
                以上为严格按 Schema 输出的 JSON。
                """;
        String cleaned = AiResultJsonCleaner.clean(dirty);
        assertEquals("""
                {
                  "intent": "COMPLEX_QA",
                  "entities": ["S5700-28P", "ERR_409"]
                }""", cleaned);
    }

    @Test
    void b6_3_graphNoiseFilterAndDegreeCapCypherValidation() {
        GraphExtractResult.EntityItem noise = new GraphExtractResult.EntityItem();
        noise.setName("公司");
        noise.setClassCode("Org");
        assertFalse(KbIngestionOrchestrator.isValidGraphEntity(noise, Set.of("Org", "Device")));

        GraphExtractResult.EntityItem invalidClass = new GraphExtractResult.EntityItem();
        invalidClass.setName("S5700-28P");
        invalidClass.setClassCode("UnknownType");
        assertFalse(KbIngestionOrchestrator.isValidGraphEntity(invalidClass, Set.of("Org", "Device")));

        GraphExtractResult.EntityItem valid = new GraphExtractResult.EntityItem();
        valid.setName("S5700-28P");
        valid.setClassCode("Device");
        assertTrue(KbIngestionOrchestrator.isValidGraphEntity(valid, Set.of("Org", "Device")));

        String cypher = """
                MATCH (s:KbEntity {tenant_id: $tenantId})-[r1:KB_REL {tenant_id: $tenantId}]->(m:KbEntity)
                WHERE s.canonical_name IN $entities
                  AND COUNT { (s)-[:KB_REL {tenant_id: $tenantId}]-() } <= $maxDegree
                  AND COUNT { (m)-[:KB_REL {tenant_id: $tenantId}]-() } <= $maxDegree
                OPTIONAL MATCH (m)-[r2:KB_REL {tenant_id: $tenantId}]->(t:KbEntity)
                RETURN CASE WHEN t IS NULL
                  THEN s.canonical_name + ' -[' + r1.relation_code + ']-> ' + m.canonical_name
                  ELSE s.canonical_name + ' -[' + r1.relation_code + ']-> ' + m.canonical_name + ' -[' + r2.relation_code + ']-> ' + t.canonical_name
                END AS path
                LIMIT 20
                """;
        CypherSecurityValidator.validateReadOnly(cypher);
    }

    @Test
    void b6_4_milvusAndEsFiltersEnforceEffectiveDateIsolation() {
        RetrievalDtos.PreFilter pf = new RetrievalDtos.PreFilter(Set.of("10"), Set.of("USER"), "", false);
        String milvusFilter = HybridRetrievalStoreClient.buildMilvusFilter(
                1L, 10L, null, null, null, Set.of("USER"), pf);
        assertTrue(milvusFilter.contains("effective_date == \"\" || effective_date <= \""),
                "Milvus 过滤必须屏蔽未来生效文档");

        List<Query> esFilters = HybridRetrievalStoreClient.buildChunkFilters(
                1L, 10L, null, null, null, Set.of("USER"), pf);
        assertTrue(esFilters.toString().contains("effective_date"),
                "ES 过滤必须包含 effective_date 生效期限制");
    }
}
