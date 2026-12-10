package com.aidemo.api.warehouse.semantic.sync;

import com.aidemo.api.warehouse.semantic.metadata.entity.SemDimension;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemMetric;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemModel;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemDimensionMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemMetricMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemModelMapper;
import com.aidemo.api.warehouse.semantic.metadata.service.SemanticMetadataEvent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 语义元数据变更事务提交后监听器：刷新 Redis 缓存并异步推送索引到 {@code kb-service}。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SemanticIndexSyncListener {

    private final SemanticCacheService cacheService;
    private final SemanticRetrievalClient retrievalClient;
    private final SemModelMapper modelMapper;
    private final SemDimensionMapper dimensionMapper;
    private final SemMetricMapper metricMapper;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private StringRedisTemplate stringRedisTemplate;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onMetadataChanged(SemanticMetadataEvent event) {
        if (event == null) {
            return;
        }
        log.info("[SemanticSync] 收到元数据变更事件: type={}, id={}, code={}, action={}",
                event.entityType(), event.entityId(), event.code(), event.action());
        cacheService.refreshAllCaches();

        String docId = event.entityType() + ":" + event.entityId();
        if (SemanticMetadataEvent.ACTION_DELETE.equals(event.action())) {
            retrievalClient.deleteDocs(List.of(docId));
            return;
        }
        SemanticRetrievalClient.SemanticDocPayload payload = buildPayload(event);
        if (payload != null) {
            retrievalClient.upsertDocs(List.of(payload));
        }
    }

    private static final String KEY_REPLAY_LOCK = "sem:sync:replay:lock";
    private static final String KEY_SYNC_RETRY = "sem:sync:retry";
    private static final String KEY_SYNC_DLQ = "sem:sync:dlq";
    private static final int MAX_RETRIES = 5;

    /**
     * 补偿重放入口（定时任务与管理端手工重放共用）：从 Redis {@code sem:sync:pending} 取出失败任务重推。
     * 加分布式锁防多 Pod 并发重放，超限或损坏记录转入死信队列 {@code sem:sync:dlq}。
     *
     * @return 本次成功重放的文档数
     */
    @Scheduled(fixedDelay = 300_000L)
    public int replayPendingCompensation() {
        if (stringRedisTemplate == null) {
            return 0;
        }
        Boolean locked = stringRedisTemplate.opsForValue()
                .setIfAbsent(KEY_REPLAY_LOCK, "1", java.time.Duration.ofSeconds(60));
        if (!Boolean.TRUE.equals(locked)) {
            log.debug("[SemanticSync] 已有其他节点正在执行补偿重放，跳过本次调度");
            return 0;
        }
        try {
            Map<Object, Object> pending = stringRedisTemplate.opsForHash().entries(SemanticCacheService.KEY_SYNC_PENDING);
            if (pending == null || pending.isEmpty()) {
                return 0;
            }
            List<String> deleteIds = new ArrayList<>();
            List<SemanticRetrievalClient.SemanticDocPayload> upsertPayloads = new ArrayList<>();
            List<String> upsertDocIds = new ArrayList<>();
            for (Map.Entry<Object, Object> entry : pending.entrySet()) {
                String docId = String.valueOf(entry.getKey());
                String val = String.valueOf(entry.getValue());
                long retryCount = incrementRetryCount(docId);
                if (retryCount > MAX_RETRIES) {
                    moveToDlq(docId, val, "超过最大重试次数 " + MAX_RETRIES);
                    continue;
                }
                if ("DELETE".equals(val)) {
                    deleteIds.add(docId);
                } else {
                    try {
                        upsertPayloads.add(objectMapper.readValue(val, SemanticRetrievalClient.SemanticDocPayload.class));
                        upsertDocIds.add(docId);
                    } catch (Exception ex) {
                        moveToDlq(docId, val, "JSON反序列化失败: " + ex.getMessage());
                    }
                }
            }
            int replayed = 0;
            if (!deleteIds.isEmpty() && retrievalClient.deleteDocs(deleteIds)) {
                replayed += deleteIds.size();
                clearRetryCounts(deleteIds);
            }
            if (!upsertPayloads.isEmpty() && retrievalClient.upsertDocs(upsertPayloads)) {
                replayed += upsertPayloads.size();
                clearRetryCounts(upsertDocIds);
            }
            if (replayed > 0) {
                log.info("[SemanticSync] 补偿重放成功: replayed={}", replayed);
            }
            return replayed;
        } finally {
            try {
                stringRedisTemplate.delete(KEY_REPLAY_LOCK);
            } catch (Exception ignored) {
                // lock TTL will expire automatically
            }
        }
    }

    private long incrementRetryCount(String docId) {
        try {
            Long cnt = stringRedisTemplate.opsForHash().increment(KEY_SYNC_RETRY, docId, 1L);
            return cnt != null ? cnt : 1L;
        } catch (Exception ex) {
            return 1L;
        }
    }

    private void clearRetryCounts(List<String> docIds) {
        if (docIds == null || docIds.isEmpty()) {
            return;
        }
        try {
            stringRedisTemplate.opsForHash().delete(KEY_SYNC_RETRY, docIds.toArray());
        } catch (Exception ignored) {
            // ignore
        }
    }

    private void moveToDlq(String docId, String rawVal, String reason) {
        log.error("[SemanticSync] 补偿任务进入死信队列 sem:sync:dlq: docId={}, reason={}", docId, reason);
        try {
            stringRedisTemplate.opsForHash().put(KEY_SYNC_DLQ, docId, rawVal != null ? rawVal : "");
            stringRedisTemplate.opsForHash().delete(SemanticCacheService.KEY_SYNC_PENDING, docId);
            stringRedisTemplate.opsForHash().delete(KEY_SYNC_RETRY, docId);
        } catch (Exception ex) {
            log.error("[SemanticSync] 写入死信队列失败: docId={}, err={}", docId, ex.getMessage());
        }
    }

    private SemanticRetrievalClient.SemanticDocPayload buildPayload(SemanticMetadataEvent event) {
        return switch (event.entityType()) {
            case SemanticMetadataEvent.TYPE_MODEL -> {
                SemModel m = modelMapper.selectById(event.entityId());
                if (m == null) {
                    yield null;
                }
                yield new SemanticRetrievalClient.SemanticDocPayload(
                        "MODEL:" + m.getId(), "MODEL", m.getCode(), m.getId(), m.getName(),
                        m.getDescription(), List.of(), List.of(), null, m.getApprovalStatus());
            }
            case SemanticMetadataEvent.TYPE_DIMENSION -> {
                SemDimension d = dimensionMapper.selectById(event.entityId());
                if (d == null) {
                    yield null;
                }
                yield new SemanticRetrievalClient.SemanticDocPayload(
                        "DIMENSION:" + d.getId(), "DIMENSION", d.getCode(), d.getModelId(), d.getName(),
                        d.getDescription(), parseStringArray(d.getSynonymsJson()),
                        parseDictKeys(d.getDictMappingJson()), null, d.getStatus());
            }
            case SemanticMetadataEvent.TYPE_METRIC -> {
                SemMetric m = metricMapper.selectById(event.entityId());
                if (m == null) {
                    yield null;
                }
                yield new SemanticRetrievalClient.SemanticDocPayload(
                        "METRIC:" + m.getId(), "METRIC", m.getCode(), m.getModelId(), m.getName(),
                        m.getFormulaDesc(), parseStringArray(m.getSynonymsJson()),
                        List.of(), m.getFormulaDesc(), m.getApprovalStatus());
            }
            default -> null;
        };
    }

    private List<String> parseStringArray(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            JsonNode node = objectMapper.readTree(json);
            if (!node.isArray()) {
                return List.of();
            }
            List<String> list = new ArrayList<>();
            for (JsonNode item : node) {
                if (!item.asText("").isBlank()) {
                    list.add(item.asText());
                }
            }
            return list;
        } catch (Exception ex) {
            return List.of();
        }
    }

    private List<String> parseDictKeys(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            JsonNode node = objectMapper.readTree(json);
            if (!node.isObject()) {
                return List.of();
            }
            List<String> keys = new ArrayList<>();
            node.fieldNames().forEachRemaining(keys::add);
            return keys;
        } catch (Exception ex) {
            return List.of();
        }
    }
}
