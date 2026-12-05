package com.aidemo.api.agent.service;

import com.aidemo.api.agent.config.AiAgentProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 只读发现类工具的本地短缓存。
 *
 * <p>缓存开关、可缓存工具编码与 TTL 全部来自配置；缓存键包含租户，本体变更事件按租户失效。
 * 这里只做通用键值缓存，不认识任何具体工具或业务对象。
 */
@Slf4j
@Component
public class ToolResponseCache {

    private final AiAgentProperties properties;
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    private record CacheEntry(String json, long expiresAtMs) {}

    public ToolResponseCache(AiAgentProperties properties) {
        this.properties = properties;
    }

    /** 命中且未过期时返回缓存内容，否则返回 null。 */
    public String get(String toolCode, Map<String, Object> args, long tenantId) {
        if (!properties.isCacheableToolCode(toolCode)) {
            return null;
        }
        CacheEntry entry = cache.get(key(toolCode, args, tenantId));
        if (entry == null) {
            return null;
        }
        if (entry.expiresAtMs() <= System.currentTimeMillis()) {
            cache.remove(key(toolCode, args, tenantId));
            return null;
        }
        return entry.json();
    }

    /** 写入缓存；不可缓存工具或空结果直接跳过。 */
    public void put(String toolCode, Map<String, Object> args, long tenantId, String json) {
        if (!properties.isCacheableToolCode(toolCode) || json == null || json.isBlank()) {
            return;
        }
        cache.put(key(toolCode, args, tenantId),
                new CacheEntry(json, System.currentTimeMillis() + properties.getToolCacheTtlMs()));
    }

    /** 本体变更后按租户清理，避免跨租户串数据。 */
    public void evictTenant(long tenantId) {
        String prefix = tenantId + ":";
        int before = cache.size();
        cache.keySet().removeIf(k -> k.startsWith(prefix));
        log.debug("工具缓存按租户失效: tenantId={}, evicted={}", tenantId, before - cache.size());
    }

    /** 测试与运维排障用：清空全部缓存。 */
    public void clear() {
        cache.clear();
    }

    public int size() {
        return cache.size();
    }

    private static String key(String toolCode, Map<String, Object> args, long tenantId) {
        return tenantId + ":" + toolCode + ":" + canonical(args);
    }

    /** 稳定序列化：Map 键排序后再拼，保证同一组参数得到同一个键。 */
    @SuppressWarnings("unchecked")
    private static String canonical(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> sorted = new TreeMap<>();
            map.forEach((k, v) -> sorted.put(String.valueOf(k), v));
            StringBuilder sb = new StringBuilder("{");
            boolean first = true;
            for (Map.Entry<String, Object> entry : sorted.entrySet()) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                sb.append(quote(entry.getKey())).append(':').append(canonical(entry.getValue()));
            }
            return sb.append('}').toString();
        }
        if (value instanceof Iterable<?> iterable) {
            List<String> items = new ArrayList<>();
            iterable.forEach(item -> items.add(canonical(item)));
            return "[" + String.join(",", items) + "]";
        }
        if (value instanceof Number || value instanceof Boolean) {
            return value.toString();
        }
        return quote(String.valueOf(value));
    }

    private static String quote(String raw) {
        return "\"" + raw.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
