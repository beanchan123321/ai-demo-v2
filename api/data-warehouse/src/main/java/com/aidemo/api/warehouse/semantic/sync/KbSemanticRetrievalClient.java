package com.aidemo.api.warehouse.semantic.sync;

import com.aidemo.common.http.RestClients;
import com.aidemo.common.result.Result;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 基于内部签名 HTTP 调用 {@code kb-service} 的 {@link SemanticRetrievalClient} 实现，
 * 带严格超时控制与 Redis/DB 关键词降级兜底。
 */
@Slf4j
@Component
public class KbSemanticRetrievalClient implements SemanticRetrievalClient {

    private static final String BIZ_SCENE = "SEMANTIC_LAYER";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(4);

    private final RestClient restClient;
    private final SemanticCacheService cacheService;
    private final ObjectMapper objectMapper;
    private final String internalToken;

    public KbSemanticRetrievalClient(
            SemanticCacheService cacheService,
            ObjectMapper objectMapper,
            @Value("${warehouse.kb.base-url:http://kb-service:8092}") String kbBaseUrl,
            @Value("${aidemo.internal-token:}") String internalToken) {
        this.cacheService = cacheService;
        this.objectMapper = objectMapper;
        this.internalToken = internalToken != null ? internalToken : "";
        String base = kbBaseUrl.endsWith("/") ? kbBaseUrl.substring(0, kbBaseUrl.length() - 1) : kbBaseUrl;
        this.restClient = RestClients.builder(CONNECT_TIMEOUT, READ_TIMEOUT)
                .baseUrl(base)
                .defaultHeader("X-Internal-Token", this.internalToken)
                .build();
    }

    @Override
    public boolean upsertDocs(List<SemanticDocPayload> docs) {
        if (docs == null || docs.isEmpty()) {
            return true;
        }
        try {
            Map<String, Object> body = Map.of("bizScene", BIZ_SCENE, "docs", docs);
            RestClient.RequestBodySpec spec = restClient.post().uri("/internal/kb/semantic-index/upsert");
            applySystemSignature(spec);
            Result<?> resp = spec.body(body).retrieve().body(Result.class);
            if (resp != null && resp.getCode() == 200) {
                cacheService.clearPendingCompensation(docs.stream().map(SemanticDocPayload::docId).toList());
                return true;
            }
            log.warn("[SemanticSync] kb-service upsert 返回异常状态: code={}", resp != null ? resp.getCode() : null);
        } catch (Exception ex) {
            log.warn("[SemanticSync] kb-service upsert 调用失败，写入补偿队列: count={}, err={}", docs.size(), ex.getMessage());
        }
        for (SemanticDocPayload doc : docs) {
            try {
                cacheService.recordPendingCompensation(doc.docId(), objectMapper.writeValueAsString(doc));
            } catch (Exception ignored) {
                // ignore serialization error
            }
        }
        return false;
    }

    @Override
    public boolean deleteDocs(List<String> docIds) {
        if (docIds == null || docIds.isEmpty()) {
            return true;
        }
        try {
            Map<String, Object> body = Map.of("bizScene", BIZ_SCENE, "docIds", docIds);
            RestClient.RequestBodySpec spec = restClient.post().uri("/internal/kb/semantic-index/delete");
            applySystemSignature(spec);
            Result<?> resp = spec.body(body).retrieve().body(Result.class);
            if (resp != null && resp.getCode() == 200) {
                cacheService.clearPendingCompensation(docIds);
                return true;
            }
            log.warn("[SemanticSync] kb-service delete 返回异常状态: code={}", resp != null ? resp.getCode() : null);
        } catch (Exception ex) {
            log.warn("[SemanticSync] kb-service delete 调用失败，写入补偿队列: count={}, err={}", docIds.size(), ex.getMessage());
        }
        for (String id : docIds) {
            cacheService.recordPendingCompensation(id, "DELETE");
        }
        return false;
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<SemanticHit> search(String query, List<String> docTypes, int topK) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("bizScene", BIZ_SCENE);
            body.put("query", query);
            if (docTypes != null && !docTypes.isEmpty()) {
                body.put("docTypes", docTypes);
            }
            body.put("topK", topK > 0 ? topK : 10);

            RestClient.RequestBodySpec spec = restClient.post().uri("/internal/kb/semantic-index/search");
            applySystemSignature(spec);
            Result<?> resp = spec.body(body).retrieve().body(Result.class);
            if (resp != null && resp.getCode() == 200 && resp.getData() instanceof Map<?, ?> data) {
                Object rawHits = data.get("hits");
                if (rawHits instanceof List<?> list && !list.isEmpty()) {
                    List<SemanticHit> hits = new ArrayList<>(list.size());
                    for (Object item : list) {
                        if (item instanceof Map<?, ?> m) {
                            Object modelVal = m.get("modelId");
                            Long modelId = modelVal instanceof Number n ? n.longValue() : null;
                            double score = m.get("score") instanceof Number n ? n.doubleValue() : 0.0;
                            hits.add(new SemanticHit(
                                    String.valueOf(m.get("docId")),
                                    String.valueOf(m.get("docType")),
                                    String.valueOf(m.get("code")),
                                    modelId,
                                    String.valueOf(m.get("name")),
                                    score,
                                    String.valueOf(m.get("source"))));
                        }
                    }
                    return hits;
                }
            }
        } catch (Exception ex) {
            log.warn("[SemanticRetrieval] kb-service 不可用，自动降级至 Redis/DB 关键词匹配: query={}, err={}",
                    query, ex.getMessage());
        }
        return cacheService.fallbackKeywordSearch(query, docTypes, topK);
    }

    private void applySystemSignature(RestClient.RequestBodySpec spec) {
        String userId = "0";
        String ts = String.valueOf(System.currentTimeMillis() / 1000L);
        spec.header("X-User-Id", userId);
        spec.header("X-Operator-Id", userId);
        spec.header("X-User-Ts", ts);
        if (!internalToken.isBlank()) {
            spec.header("X-User-Sig", sign(internalToken, userId + ":" + ts));
        }
    }

    private static String sign(String secret, String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            return "";
        }
    }
}
