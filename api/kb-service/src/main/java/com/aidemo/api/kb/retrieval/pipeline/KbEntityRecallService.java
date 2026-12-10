package com.aidemo.api.kb.retrieval.pipeline;

import com.aidemo.api.kb.base.entity.KbWikiPage;
import com.aidemo.api.kb.base.mapper.KbWikiPageMapper;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.retrieval.dto.EntityRecallDtos;
import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import com.aidemo.api.kb.retrieval.mapper.KbChunkEntityMapper;
import com.aidemo.api.kb.retrieval.store.RetrievalStoreClient;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * ENTITY_RECALL_MODE：LLM Wiki + ES BM25 + Milvus 三路并集召回，抽取并去重业务实体主键。
 * <p>不走意图漏斗、Wiki 短路、Rerank/MMR；召回上限放宽并记录是否触顶（truncated）。
 * 可见空间/文档 ACL 与 QA_MODE 完全一致（复用 {@link KbRetrievalService#resolveScopedAccess}）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KbEntityRecallService {

    private static final String BIZ_SCENE_EMBED = "kb-query-embed";
    private static final int CHUNK_LOOKUP_BATCH = 500;
    private static final ObjectMapper JSON = new ObjectMapper();

    private final KbRetrievalService retrievalService;
    private final RetrievalStoreClient storeClient;
    private final AiGatewayClient aiGatewayClient;
    private final IngestionProperties properties;
    private final KbWikiPageMapper wikiPageMapper;
    private final KbChunkEntityMapper chunkEntityMapper;

    /** 路召回内部结果：命中数用于饱和（截断）判定。 */
    private record Paths(List<RetrievalDtos.WikiHit> wiki,
                         List<RetrievalDtos.ChunkCandidate> bm25,
                         List<RetrievalDtos.ChunkCandidate> vec) {}

    public EntityRecallDtos.EntityRecallResult recall(long tenantId, java.util.Set<String> aclRoles,
                                                      EntityRecallDtos.EntityRecallRequest req) {
        if (req == null || isBlank(req.query()) || isBlank(req.entityType())) {
            throw new BusinessException(400, "query 与 entityType 不能为空");
        }
        IngestionProperties.Retrieval cfg = properties.getRetrieval();
        int maxTopK = Math.max(1, cfg.getEntityRecallMaxTopK());
        int requested = req.topK() == null ? cfg.getEntityRecallDefaultTopK() : req.topK();
        int topK = Math.max(1, Math.min(requested, maxTopK));
        String entityType = req.entityType().trim();

        KbRetrievalService.ScopedAccess scoped = retrievalService.resolveScopedAccess(tenantId, req.kbId());
        if (scoped.emptyAccess() || (scoped.readableDocIds() != null && scoped.readableDocIds().isEmpty())) {
            return EntityRecallDtos.EntityRecallResult.empty(entityType, topK);
        }
        RetrievalDtos.PreFilter preFilter = new RetrievalDtos.PreFilter(
                scoped.orgScope(), aclRoles == null ? Set.of() : aclRoles,
                isBlank(req.bizEntity()) ? null : req.bizEntity().trim(), false);

        Paths paths = runThreePaths(tenantId, aclRoles, req, scoped, preFilter, topK, cfg);
        return assemble(tenantId, entityType, req.idKindHint(), topK, scoped, paths);
    }

    private Paths runThreePaths(long tenantId, Set<String> aclRoles, EntityRecallDtos.EntityRecallRequest req,
                                KbRetrievalService.ScopedAccess scoped, RetrievalDtos.PreFilter preFilter,
                                int topK, IngestionProperties.Retrieval cfg) {
        long timeoutMs = Math.max(200L, cfg.getTierTimeoutMs());
        try (ExecutorService vte = Executors.newVirtualThreadPerTaskExecutor()) {
            CompletableFuture<List<RetrievalDtos.WikiHit>> wikiF = CompletableFuture.supplyAsync(() -> {
                List<RetrievalDtos.WikiHit> raw = scoped.scoped()
                        ? storeClient.searchWiki(tenantId, aclRoles, req.kbId(), scoped.visibleKbIds(), null, req.query(), topK)
                        : storeClient.searchWiki(tenantId, aclRoles, req.kbId(), null, req.query(), topK);
                return retrievalService.filterReadableWikiHits(tenantId, scoped, raw);
            }, vte).orTimeout(timeoutMs, TimeUnit.MILLISECONDS).exceptionally(ex -> degrade("Wiki", ex));

            CompletableFuture<List<RetrievalDtos.ChunkCandidate>> bm25F = CompletableFuture.supplyAsync(() ->
                    scoped.scoped()
                            ? storeClient.searchBm25(tenantId, aclRoles, req.kbId(), scoped.visibleKbIds(), null,
                                    scoped.readableDocIds(), preFilter, req.query(), topK)
                            : storeClient.searchBm25(tenantId, aclRoles, req.kbId(), null, null, null,
                                    preFilter, req.query(), topK), vte)
                    .orTimeout(timeoutMs, TimeUnit.MILLISECONDS).exceptionally(ex -> degrade("ES BM25", ex));

            CompletableFuture<List<RetrievalDtos.ChunkCandidate>> vecF = CompletableFuture.supplyAsync(() -> {
                AiGatewayClient.EmbeddingResult emb = aiGatewayClient.embed(tenantId, BIZ_SCENE_EMBED, List.of(req.query()));
                float[] qVec = emb.getVectors() != null && !emb.getVectors().isEmpty() ? emb.getVectors().getFirst() : null;
                if (qVec == null) {
                    return List.<RetrievalDtos.ChunkCandidate>of();
                }
                return scoped.scoped()
                        ? storeClient.searchVector(tenantId, aclRoles, req.kbId(), scoped.visibleKbIds(), null,
                                scoped.readableDocIds(), preFilter, qVec, topK)
                        : storeClient.searchVector(tenantId, aclRoles, req.kbId(), null, null, null,
                                preFilter, qVec, topK);
            }, vte).orTimeout(timeoutMs, TimeUnit.MILLISECONDS).exceptionally(ex -> degrade("Milvus", ex));
            return new Paths(wikiF.join(), bm25F.join(), vecF.join());
        }
    }

    private static <T> List<T> degrade(String path, Throwable ex) {
        log.warn("实体召回 {} 路超时或异常，已降级为空: err={}", path, ex.getMessage());
        return List.of();
    }

    private EntityRecallDtos.EntityRecallResult assemble(long tenantId, String entityType, String idKindHint,
                                                         int topK, KbRetrievalService.ScopedAccess scoped, Paths paths) {
        String wikiKind = EntityRecallDtos.ID_KIND_CANDIDATE_NAME.equalsIgnoreCase(idKindHint)
                ? EntityRecallDtos.ID_KIND_CANDIDATE_NAME : EntityRecallDtos.ID_KIND_PRIMARY_KEY;
        // id -> kind，保持首次出现顺序（Wiki 优先，其后 BM25、向量）
        Map<String, String> ids = new LinkedHashMap<>();
        List<EntityRecallDtos.EntityCitation> citations = new ArrayList<>();

        collectWikiEntities(tenantId, entityType, wikiKind, paths.wiki(), ids, citations);
        Set<Long> chunkOrder = new LinkedHashSet<>();
        paths.bm25().forEach(c -> chunkOrder.add(c.chunkId()));
        paths.vec().forEach(c -> chunkOrder.add(c.chunkId()));
        collectChunkEntities(tenantId, entityType, new ArrayList<>(chunkOrder), ids, citations);

        boolean truncated = paths.wiki().size() >= topK || paths.bm25().size() >= topK || paths.vec().size() >= topK;
        String resultKind = ids.containsValue(EntityRecallDtos.ID_KIND_PRIMARY_KEY)
                ? EntityRecallDtos.ID_KIND_PRIMARY_KEY
                : (ids.isEmpty() ? EntityRecallDtos.ID_KIND_PRIMARY_KEY : EntityRecallDtos.ID_KIND_CANDIDATE_NAME);
        List<String> entityIds = new ArrayList<>();
        ids.forEach((id, kind) -> {
            if (kind.equals(resultKind)) {
                entityIds.add(id);
            }
        });
        return new EntityRecallDtos.EntityRecallResult(entityType, resultKind, List.copyOf(entityIds), ids.size(),
                truncated, topK, paths.wiki().size(), paths.bm25().size(), paths.vec().size(), citations);
    }

    private void collectWikiEntities(long tenantId, String entityType, String wikiKind,
                                     List<RetrievalDtos.WikiHit> hits, Map<String, String> ids,
                                     List<EntityRecallDtos.EntityCitation> citations) {
        if (hits.isEmpty()) {
            return;
        }
        List<Long> wikiIds = hits.stream().map(RetrievalDtos.WikiHit::wikiId).filter(i -> i > 0).distinct().toList();
        if (wikiIds.isEmpty()) {
            return;
        }
        List<KbWikiPage> pages = wikiPageMapper.selectByIds(tenantId, wikiIds);
        if (pages == null) {
            return;
        }
        for (KbWikiPage page : pages) {
            if (page.getEntityType() == null || !entityType.equalsIgnoreCase(page.getEntityType())) {
                continue;
            }
            List<String> parsed = parseEntityIds(page.getEntityIds());
            if (parsed.isEmpty()) {
                continue;
            }
            parsed.forEach(id -> ids.putIfAbsent(id, wikiKind));
            citations.add(new EntityRecallDtos.EntityCitation("WIKI", page.getId(), List.of()));
        }
    }

    private void collectChunkEntities(long tenantId, String entityType, List<Long> chunkIds,
                                      Map<String, String> ids, List<EntityRecallDtos.EntityCitation> citations) {
        Map<Long, List<Long>> chunksByDoc = new LinkedHashMap<>();
        for (int from = 0; from < chunkIds.size(); from += CHUNK_LOOKUP_BATCH) {
            List<Long> batch = chunkIds.subList(from, Math.min(chunkIds.size(), from + CHUNK_LOOKUP_BATCH));
            for (KbChunkEntityMapper.Row row : chunkEntityMapper.selectByChunkIds(tenantId, entityType, batch)) {
                String kind = row.getIdKind() == null ? EntityRecallDtos.ID_KIND_PRIMARY_KEY
                        : row.getIdKind().toUpperCase(Locale.ROOT);
                ids.putIfAbsent(row.getEntityId(), kind);
                chunksByDoc.computeIfAbsent(row.getDocId(), k -> new ArrayList<>()).add(row.getChunkId());
            }
        }
        chunksByDoc.forEach((docId, cids) -> citations.add(
                new EntityRecallDtos.EntityCitation("CHUNK", docId, cids.stream().distinct().toList())));
    }

    static List<String> parseEntityIds(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<String> raw = JSON.readValue(json, new TypeReference<List<String>>() { });
            return raw.stream().filter(s -> s != null && !s.isBlank()).map(String::trim).toList();
        } catch (Exception ex) {
            log.debug("Wiki entity_ids 非 JSON 字符串数组，忽略: {}", ex.getMessage());
            return List.of();
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
