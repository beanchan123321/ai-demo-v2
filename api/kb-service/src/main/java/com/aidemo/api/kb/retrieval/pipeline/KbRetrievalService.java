package com.aidemo.api.kb.retrieval.pipeline;

import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.retrieval.dto.IntentResult;
import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import com.aidemo.api.kb.retrieval.intent.IntentFunnelService;
import com.aidemo.api.kb.retrieval.merge.WindowIntervalMerger;
import com.aidemo.api.kb.retrieval.store.RetrievalStoreClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Phase 2 核心检索编排器：
 * 意图漏斗 -> 第一梯队(Wiki + 图谱)高分短路 -> 第二梯队(虚拟线程并发 ES BM25 + Milvus) -> RRF -> 按需 Rerank -> 窗口区间合并。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KbRetrievalService {

    private static final String BIZ_SCENE_EMBED = "kb-query-embed";
    private static final String BIZ_SCENE_RERANK = "kb-rerank";

    private final IntentFunnelService intentFunnelService;
    private final RetrievalStoreClient storeClient;
    private final AiGatewayClient aiGatewayClient;
    private final WindowIntervalMerger intervalMerger;
    private final IngestionProperties properties;

    public RetrievalDtos.RetrievalContext retrieve(long tenantId,
                                                   Set<String> aclRoles,
                                                   Long kbId,
                                                   List<Long> categoryIds,
                                                   String query) {
        RetrievalDtos.RetrievalContext ctx = new RetrievalDtos.RetrievalContext();
        RetrievalDtos.RetrievalTrace trace = ctx.getTrace();

        // 1. 意图漏斗 L1 + L2
        IntentResult intent = intentFunnelService.analyze(tenantId, query);
        trace.setL1Intent(intent.getL1Intent().name());

        if (intent.getL1Intent() == IntentResult.L1Intent.CHITCHAT) {
            trace.setL2Triggered(false);
            trace.setChatModel(properties.getAiGateway().getChatFastLogicCode());
            return ctx;
        }
        trace.setL2Triggered(true);

        String effectiveQuery = intent.getRewrittenQuery() != null && !intent.getRewrittenQuery().isBlank()
                ? intent.getRewrittenQuery() : query;
        List<Long> effectiveCats = (categoryIds != null && !categoryIds.isEmpty())
                ? categoryIds : intent.getCategoryIds();

        // 2. 第一梯队并发：ES kb_wiki_idx + Neo4j 1~2 跳子图
        List<RetrievalDtos.WikiHit> wikiHits;
        List<String> graphPaths;
        try (ExecutorService vte = Executors.newVirtualThreadPerTaskExecutor()) {
            CompletableFuture<List<RetrievalDtos.WikiHit>> wikiFuture = CompletableFuture.supplyAsync(
                    () -> storeClient.searchWiki(tenantId, aclRoles, kbId, effectiveCats, effectiveQuery, 3), vte);
            CompletableFuture<List<String>> graphFuture = CompletableFuture.supplyAsync(
                    () -> (intent.isNeedGraph() || !intent.getEntities().isEmpty())
                            ? storeClient.queryGraphPaths(tenantId, intent.getEntities(), 2)
                            : List.of(), vte);
            wikiHits = wikiFuture.join();
            graphPaths = graphFuture.join();
        }
        ctx.setWikiHits(wikiHits);
        ctx.setGraphPaths(graphPaths);

        // 3. Wiki 高分命中短路判定
        IngestionProperties.Retrieval cfg = properties.getRetrieval();
        if (!wikiHits.isEmpty()
                && wikiHits.getFirst().score() >= cfg.getWikiHitThreshold()
                && !intent.isNeedDetail()) {
            trace.setWikiShortCircuit(true);
            trace.setVectorFallback(false);
            trace.setRerankTriggered(false);
            trace.setChatModel(properties.getAiGateway().getChatFastLogicCode());
            return ctx;
        }

        // 4. 第二梯队兜底召回：虚拟线程并发 ES BM25 + Milvus 向量
        trace.setWikiShortCircuit(false);
        trace.setVectorFallback(true);
        List<RetrievalDtos.ChunkCandidate> bm25List;
        List<RetrievalDtos.ChunkCandidate> vecList;
        try (ExecutorService vte = Executors.newVirtualThreadPerTaskExecutor()) {
            CompletableFuture<List<RetrievalDtos.ChunkCandidate>> bm25Future = CompletableFuture.supplyAsync(
                    () -> storeClient.searchBm25(tenantId, aclRoles, kbId, effectiveCats, effectiveQuery, cfg.getBm25TopK()), vte);
            CompletableFuture<List<RetrievalDtos.ChunkCandidate>> vecFuture = CompletableFuture.supplyAsync(() -> {
                AiGatewayClient.EmbeddingResult emb = aiGatewayClient.embed(tenantId, BIZ_SCENE_EMBED, List.of(effectiveQuery));
                float[] qVec = emb.getVectors() != null && !emb.getVectors().isEmpty() ? emb.getVectors().getFirst() : null;
                if (qVec == null) {
                    return List.of();
                }
                return storeClient.searchVector(tenantId, aclRoles, kbId, effectiveCats, qVec, cfg.getVectorTopK());
            }, vte);
            bm25List = bm25Future.join();
            vecList = vecFuture.join();
        }

        // 5. 轻量 RRF 融合去重
        List<RetrievalDtos.ChunkCandidate> rrfCandidates = fuseRrf(bm25List, vecList, cfg.getRrfK());

        // 6. 按需 Rerank 判定
        List<RetrievalDtos.ChunkCandidate> finalCandidates = rrfCandidates;
        if (shouldRerank(rrfCandidates, cfg)) {
            trace.setRerankTriggered(true);
            finalCandidates = applyRerank(tenantId, effectiveQuery, rrfCandidates, cfg.getFinalTopK());
        } else {
            trace.setRerankTriggered(false);
            if (finalCandidates.size() > cfg.getFinalTopK()) {
                finalCandidates = finalCandidates.subList(0, cfg.getFinalTopK());
            }
        }

        // 7. 窗口区间合并（按 doc_id 分组，利用 window_start / window_end 去重）
        ctx.setMergedPassages(intervalMerger.merge(finalCandidates));
        trace.setChatModel(properties.getAiGateway().getChatStrongLogicCode());
        return ctx;
    }

    private List<RetrievalDtos.ChunkCandidate> fuseRrf(List<RetrievalDtos.ChunkCandidate> bm25,
                                                     List<RetrievalDtos.ChunkCandidate> vec,
                                                     int k) {
        Map<Long, RetrievalDtos.ChunkCandidate> byChunkId = new LinkedHashMap<>();
        Map<Long, Double> scores = new LinkedHashMap<>();

        accumulateRrf(bm25, k, byChunkId, scores);
        accumulateRrf(vec, k, byChunkId, scores);

        return scores.entrySet().stream()
                .sorted(Map.Entry.<Long, Double>comparingByValue().reversed())
                .map(e -> {
                    RetrievalDtos.ChunkCandidate c = byChunkId.get(e.getKey());
                    return new RetrievalDtos.ChunkCandidate(
                            c.chunkId(), c.docId(), c.content(), c.windowContent(),
                            c.windowStart(), c.windowEnd(), e.getValue());
                })
                .toList();
    }

    private void accumulateRrf(List<RetrievalDtos.ChunkCandidate> list,
                               int k,
                               Map<Long, RetrievalDtos.ChunkCandidate> byChunkId,
                               Map<Long, Double> scores) {
        if (list == null) {
            return;
        }
        for (int i = 0; i < list.size(); i++) {
            RetrievalDtos.ChunkCandidate c = list.get(i);
            byChunkId.putIfAbsent(c.chunkId(), c);
            scores.merge(c.chunkId(), 1.0 / (k + i + 1), Double::sum);
        }
    }

    private boolean shouldRerank(List<RetrievalDtos.ChunkCandidate> candidates, IngestionProperties.Retrieval cfg) {
        if (candidates.size() > cfg.getRerankMinCandidates()) {
            return true;
        }
        if (candidates.size() >= 2) {
            double gap = candidates.get(0).score() - candidates.get(1).score();
            return gap < cfg.getRerankAmbiguityGap();
        }
        return false;
    }

    private List<RetrievalDtos.ChunkCandidate> applyRerank(long tenantId,
                                                         String query,
                                                         List<RetrievalDtos.ChunkCandidate> candidates,
                                                         int topN) {
        List<String> docs = candidates.stream()
                .map(c -> c.windowContent() != null && !c.windowContent().isBlank() ? c.windowContent() : c.content())
                .toList();
        AiGatewayClient.RerankResult rr = aiGatewayClient.rerank(tenantId, BIZ_SCENE_RERANK, query, docs, topN);
        if (rr == null || rr.getResults() == null || rr.getResults().isEmpty()) {
            return candidates.stream().limit(topN).toList();
        }
        List<RetrievalDtos.ChunkCandidate> reranked = new ArrayList<>();
        for (AiGatewayClient.RerankItem item : rr.getResults().stream()
                .sorted(Comparator.comparingDouble(AiGatewayClient.RerankItem::getScore).reversed())
                .limit(topN)
                .toList()) {
            int idx = item.getIndex() != null ? item.getIndex() : -1;
            if (idx >= 0 && idx < candidates.size()) {
                RetrievalDtos.ChunkCandidate orig = candidates.get(idx);
                reranked.add(new RetrievalDtos.ChunkCandidate(
                        orig.chunkId(), orig.docId(), orig.content(), orig.windowContent(),
                        orig.windowStart(), orig.windowEnd(), item.getScore()));
            }
        }
        return reranked;
    }
}
