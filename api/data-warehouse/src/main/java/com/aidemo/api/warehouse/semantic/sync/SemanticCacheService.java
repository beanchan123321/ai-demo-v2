package com.aidemo.api.warehouse.semantic.sync;

import com.aidemo.api.warehouse.semantic.metadata.entity.SemDimension;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemMetric;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemModel;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemDimensionMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemMetricMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemModelMapper;
import com.aidemo.api.warehouse.semantic.metadata.service.SemanticApprovalStatus;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 语义层 Redis 元数据缓存与 {@code kb-service} 不可用时的关键词/同义词降级检索服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SemanticCacheService {

    public static final String KEY_PUBLISHED_METRICS = "sem:meta:published:metrics";
    public static final String KEY_ACTIVE_DIMENSIONS = "sem:meta:active:dimensions";
    public static final String KEY_PUBLISHED_MODELS = "sem:meta:published:models";
    public static final String KEY_SYNC_PENDING = "sem:sync:pending";
    private static final Duration CACHE_TTL = Duration.ofHours(6);

    private final SemModelMapper modelMapper;
    private final SemDimensionMapper dimensionMapper;
    private final SemMetricMapper metricMapper;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private StringRedisTemplate stringRedisTemplate;

    public void refreshAllCaches() {
        if (stringRedisTemplate == null) {
            return;
        }
        try {
            List<SemModel> models = modelMapper.selectList(null, SemanticApprovalStatus.PUBLISHED);
            List<SemDimension> dims = dimensionMapper.selectList(null, null, "ACTIVE");
            List<SemMetric> metrics = metricMapper.selectList(null, null, SemanticApprovalStatus.PUBLISHED);
            stringRedisTemplate.opsForValue().set(KEY_PUBLISHED_MODELS, objectMapper.writeValueAsString(models), CACHE_TTL);
            stringRedisTemplate.opsForValue().set(KEY_ACTIVE_DIMENSIONS, objectMapper.writeValueAsString(dims), CACHE_TTL);
            stringRedisTemplate.opsForValue().set(KEY_PUBLISHED_METRICS, objectMapper.writeValueAsString(metrics), CACHE_TTL);
            log.info("[SemanticCache] Redis 语义缓存已刷新: models={}, dims={}, metrics={}",
                    models.size(), dims.size(), metrics.size());
        } catch (Exception ex) {
            log.warn("[SemanticCache] 刷新 Redis 语义缓存失败: err={}", ex.getMessage());
        }
    }

    public void recordPendingCompensation(String docId, String payloadJson) {
        if (stringRedisTemplate == null || docId == null) {
            return;
        }
        try {
            stringRedisTemplate.opsForHash().put(KEY_SYNC_PENDING, docId, payloadJson != null ? payloadJson : "");
        } catch (Exception ex) {
            log.warn("[SemanticCache] 写入索引补偿队列失败: docId={}, err={}", docId, ex.getMessage());
        }
    }

    public void clearPendingCompensation(List<String> docIds) {
        if (stringRedisTemplate == null || docIds == null || docIds.isEmpty()) {
            return;
        }
        try {
            stringRedisTemplate.opsForHash().delete(KEY_SYNC_PENDING, docIds.toArray());
        } catch (Exception ex) {
            log.debug("[SemanticCache] 清理索引补偿队列失败: err={}", ex.getMessage());
        }
    }

    /**
     * 降级检索：从 Redis 缓存（或 DB 兜底）按关键词与同义词匹配指标与维度。
     */
    public List<SemanticRetrievalClient.SemanticHit> fallbackKeywordSearch(
            String query, List<String> docTypes, int topK) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        String normalized = query.trim().toLowerCase(Locale.ROOT);
        int limit = topK > 0 ? topK : 10;
        List<SemanticRetrievalClient.SemanticHit> hits = new ArrayList<>();

        boolean includeMetric = docTypes == null || docTypes.isEmpty() || docTypes.contains("METRIC");
        boolean includeDim = docTypes == null || docTypes.isEmpty() || docTypes.contains("DIMENSION");

        if (includeMetric) {
            for (SemMetric m : loadPublishedMetrics()) {
                double score = scoreTextMatch(normalized, m.getCode(), m.getName(), m.getSynonymsJson(), m.getFormulaDesc());
                if (score > 0) {
                    hits.add(new SemanticRetrievalClient.SemanticHit(
                            "METRIC:" + m.getId(), "METRIC", m.getCode(), m.getModelId(), m.getName(), score, "FALLBACK_LOCAL"));
                }
            }
        }
        if (includeDim) {
            for (SemDimension d : loadActiveDimensions()) {
                double score = scoreTextMatch(normalized, d.getCode(), d.getName(), d.getSynonymsJson(), d.getDictMappingJson());
                if (score > 0) {
                    hits.add(new SemanticRetrievalClient.SemanticHit(
                            "DIMENSION:" + d.getId(), "DIMENSION", d.getCode(), d.getModelId(), d.getName(), score, "FALLBACK_LOCAL"));
                }
            }
        }
        hits.sort(Comparator.comparingDouble(SemanticRetrievalClient.SemanticHit::score).reversed());
        return hits.size() > limit ? hits.subList(0, limit) : hits;
    }

    private List<SemMetric> loadPublishedMetrics() {
        if (stringRedisTemplate != null) {
            try {
                String json = stringRedisTemplate.opsForValue().get(KEY_PUBLISHED_METRICS);
                if (json != null && !json.isBlank()) {
                    return objectMapper.readValue(json, new TypeReference<>() {});
                }
            } catch (Exception ex) {
                log.debug("[SemanticCache] 读取 Redis 指标缓存失败，回源 DB: {}", ex.getMessage());
            }
        }
        List<SemMetric> dbMetrics = metricMapper.selectList(null, null, SemanticApprovalStatus.PUBLISHED);
        if (stringRedisTemplate != null && dbMetrics != null) {
            try {
                stringRedisTemplate.opsForValue().set(
                        KEY_PUBLISHED_METRICS, objectMapper.writeValueAsString(dbMetrics), CACHE_TTL);
            } catch (Exception ex) {
                log.debug("[SemanticCache] 回写 Redis 指标缓存失败: {}", ex.getMessage());
            }
        }
        return dbMetrics;
    }

    private List<SemDimension> loadActiveDimensions() {
        if (stringRedisTemplate != null) {
            try {
                String json = stringRedisTemplate.opsForValue().get(KEY_ACTIVE_DIMENSIONS);
                if (json != null && !json.isBlank()) {
                    return objectMapper.readValue(json, new TypeReference<>() {});
                }
            } catch (Exception ex) {
                log.debug("[SemanticCache] 读取 Redis 维度缓存失败，回源 DB: {}", ex.getMessage());
            }
        }
        List<SemDimension> dbDims = dimensionMapper.selectList(null, null, "ACTIVE");
        if (stringRedisTemplate != null && dbDims != null) {
            try {
                stringRedisTemplate.opsForValue().set(
                        KEY_ACTIVE_DIMENSIONS, objectMapper.writeValueAsString(dbDims), CACHE_TTL);
            } catch (Exception ex) {
                log.debug("[SemanticCache] 回写 Redis 维度缓存失败: {}", ex.getMessage());
            }
        }
        return dbDims;
    }

    private double scoreTextMatch(String query, String code, String name, String synonymsJson, String extra) {
        double score = 0.0;
        if (code != null && query.contains(code.toLowerCase(Locale.ROOT))) {
            score += 3.0;
        }
        if (name != null && (query.contains(name.toLowerCase(Locale.ROOT)) || name.toLowerCase(Locale.ROOT).contains(query))) {
            score += 2.5;
        }
        if (synonymsJson != null && !synonymsJson.isBlank()) {
            try {
                JsonNode arr = objectMapper.readTree(synonymsJson);
                if (arr.isArray()) {
                    for (JsonNode item : arr) {
                        String syn = item.asText("").toLowerCase(Locale.ROOT);
                        if (!syn.isBlank() && (query.contains(syn) || syn.contains(query))) {
                            score += 2.0;
                            break;
                        }
                    }
                }
            } catch (Exception ignored) {
                // ignore malformed synonyms
            }
        }
        if (extra != null && extra.toLowerCase(Locale.ROOT).contains(query)) {
            score += 1.0;
        }
        return score;
    }
}
