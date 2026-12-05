package com.aidemo.api.agent.client;

import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.service.ToolResponseCache;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 只读工具缓存行为回归：缓存范围、租户隔离、TTL 与参数规范化。
 *
 * <p>缓存是注册表驱动路由的性能旁路，不允许退化成按工具编码的分支逻辑，
 * 也不允许跨租户复用结果。
 */
class ToolResponseCacheTest {

    private AiAgentProperties properties;
    private ToolResponseCache cache;

    @BeforeEach
    void setUp() {
        properties = new AiAgentProperties();
        properties.setCacheableToolCodes(List.of("ontology_list_classes"));
        properties.setToolCacheTtlMs(60_000L);
        cache = new ToolResponseCache(properties);
    }

    @Test
    @DisplayName("可缓存工具命中后返回同一内容")
    void cacheableToolHits() {
        Map<String, Object> args = Map.of("keyword", "异常");
        cache.put("ontology_list_classes", args, 1L, "{\"data\":[]}");

        assertEquals("{\"data\":[]}", cache.get("ontology_list_classes", args, 1L));
        assertEquals(1, cache.size());
    }

    @Test
    @DisplayName("未配置为可缓存的工具不写入也不读取")
    void nonCacheableToolIsSkipped() {
        cache.put("ontology_action_dispatch", Map.of(), 1L, "{\"data\":1}");

        assertNull(cache.get("ontology_action_dispatch", Map.of(), 1L));
        assertEquals(0, cache.size());
    }

    @Test
    @DisplayName("参数顺序不同但内容相同视为同一缓存键")
    void argumentOrderDoesNotSplitCacheKey() {
        Map<String, Object> first = new java.util.LinkedHashMap<>();
        first.put("a", 1);
        first.put("b", "x");
        Map<String, Object> second = new java.util.LinkedHashMap<>();
        second.put("b", "x");
        second.put("a", 1);

        cache.put("ontology_list_classes", first, 1L, "hit");

        assertEquals("hit", cache.get("ontology_list_classes", second, 1L));
        assertEquals(1, cache.size());
    }

    @Test
    @DisplayName("按租户失效只清当前租户，其他租户不受影响")
    void evictTenantOnlyClearsThatTenant() {
        cache.put("ontology_list_classes", Map.of(), 1L, "t1");
        cache.put("ontology_list_classes", Map.of(), 2L, "t2");

        cache.evictTenant(1L);

        assertNull(cache.get("ontology_list_classes", Map.of(), 1L));
        assertEquals("t2", cache.get("ontology_list_classes", Map.of(), 2L));
        assertEquals(1, cache.size());
    }

    @Test
    @DisplayName("TTL 过期后不再返回旧结果")
    void expiredEntryIsEvicted() {
        properties.setToolCacheTtlMs(1L);
        cache.put("ontology_list_classes", Map.of(), 1L, "stale");

        sleepQuietly(20L);

        assertNull(cache.get("ontology_list_classes", Map.of(), 1L));
        assertEquals(0, cache.size());
    }

    @Test
    @DisplayName("TTL 非正数时缓存整体关闭")
    void nonPositiveTtlDisablesCache() {
        properties.setToolCacheTtlMs(0L);
        cache.put("ontology_list_classes", Map.of(), 1L, "ignored");

        assertNull(cache.get("ontology_list_classes", Map.of(), 1L));
        assertEquals(0, cache.size());
    }

    @Test
    @DisplayName("空结果不写缓存，避免把失败当成命中")
    void blankResultIsNotCached() {
        cache.put("ontology_list_classes", Map.of(), 1L, "  ");
        cache.put("ontology_list_classes", Map.of(), 1L, null);

        assertEquals(0, cache.size());
    }

    @Test
    @DisplayName("嵌套参数也能稳定序列化并命中")
    void nestedArgumentsAreCanonicalised() {
        Map<String, Object> args = Map.of(
                "filter", Map.of("status", List.of("A", "B"), "limit", 10),
                "flag", true);
        cache.put("ontology_list_classes", args, 1L, "nested");

        String hit = cache.get("ontology_list_classes", args, 1L);
        assertNotNull(hit);
        assertEquals("nested", hit);
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
