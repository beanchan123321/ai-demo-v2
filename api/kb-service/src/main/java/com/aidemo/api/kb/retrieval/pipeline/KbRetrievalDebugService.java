package com.aidemo.api.kb.retrieval.pipeline;

import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.service.KbBaseService;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * RAG 检索命中调试服务：
 * 强制租户 + 空间 ACL 校验，外部向量/全文引擎离线时自动降级为 MySQL 切片关键词打分。
 */
@Slf4j
@Service
public class KbRetrievalDebugService {

    private static final Pattern TOKEN_PATTERN = Pattern.compile("[\\p{IsHan}]{2,6}|[A-Za-z0-9_-]{2,24}");

    private final KbBaseService kbBaseService;
    private final KbRetrievalService retrievalService;
    private final KbDocumentMapper documentMapper;
    private final KbChunkMapper chunkMapper;
    private final IngestionProperties properties;

    public KbRetrievalDebugService(KbBaseService kbBaseService,
                                   KbRetrievalService retrievalService,
                                   KbDocumentMapper documentMapper,
                                   KbChunkMapper chunkMapper,
                                   IngestionProperties properties) {
        this.kbBaseService = kbBaseService;
        this.retrievalService = retrievalService;
        this.documentMapper = documentMapper;
        this.chunkMapper = chunkMapper;
        this.properties = properties;
    }

    public record DebugReq(
            @NotNull(message = "知识空间不能为空") Long kbId,
            @NotBlank(message = "调试问题不能为空") String query,
            Integer topK,
            Double vectorWeight,
            Double bm25Weight,
            Boolean rerankEnabled,
            Double rerankThreshold
    ) {}

    public record DebugHitVO(
            Long chunkId,
            Long docId,
            String docTitle,
            String content,
            double vectorScore,
            double bm25Score,
            double rrfScore,
            double rerankScore,
            double finalScore,
            String source
    ) {}

    public record DebugRespVO(
            Long kbId,
            String kbName,
            String mode,
            int effectiveTopK,
            boolean rerankApplied,
            double rerankThreshold,
            long latencyMs,
            List<String> graphPaths,
            List<DebugHitVO> hits
    ) {}

    public DebugRespVO debug(DebugReq req) {
        long start = System.currentTimeMillis();
        long tenantId = TenantContext.tenantId();
        KbBase base = kbBaseService.get(req.kbId());

        int topK = clampInt(req.topK(), base.getRagTopK() != null ? base.getRagTopK() : 5, 1, 20);
        double vecW = clampDouble(req.vectorWeight(), base.getRagVectorWeight() != null ? base.getRagVectorWeight() : 0.60, 0.0, 1.0);
        double bmW = clampDouble(req.bm25Weight(), base.getRagBm25Weight() != null ? base.getRagBm25Weight() : 0.40, 0.0, 1.0);
        boolean rerank = req.rerankEnabled() != null
                ? req.rerankEnabled()
                : !Boolean.FALSE.equals(base.getRagRerankEnabled());
        double threshold = clampDouble(
                req.rerankThreshold(), base.getRagRerankThreshold() != null ? base.getRagRerankThreshold() : 0.35, 0.0, 1.0);

        boolean hybridEnabled = properties.getEs().isEnabled() || properties.getMilvus().isEnabled();
        if (hybridEnabled) {
            try {
                RetrievalDtos.RetrievalContext ctx = retrievalService.retrieve(
                        tenantId, TenantContext.aclRoles(), req.kbId(), null, req.query().trim());
                if (ctx != null && ctx.getMergedPassages() != null && !ctx.getMergedPassages().isEmpty()) {
                    List<DebugHitVO> hits = new ArrayList<>();
                    int idx = 0;
                    for (var mp : ctx.getMergedPassages()) {
                        if (hits.size() >= topK) {
                            break;
                        }
                        double baseScore = Math.max(0.1, 0.95 - idx * 0.08);
                        idx++;
                        Long cid = mp.chunkIds() != null && !mp.chunkIds().isEmpty() ? mp.chunkIds().getFirst() : null;
                        double finalScore = round4(baseScore);
                        if (!rerank || finalScore >= threshold) {
                            hits.add(new DebugHitVO(
                                    cid,
                                    mp.docId(),
                                    "文档 #" + mp.docId(),
                                    mp.text(),
                                    round4(baseScore * vecW),
                                    round4(baseScore * bmW),
                                    finalScore,
                                    rerank ? finalScore : 0.0,
                                    finalScore,
                                    "HYBRID"
                            ));
                        }
                    }
                    return new DebugRespVO(
                            base.getId(),
                            base.getName(),
                            "HYBRID",
                            topK,
                            rerank,
                            threshold,
                            System.currentTimeMillis() - start,
                            ctx.getGraphPaths() != null ? ctx.getGraphPaths() : List.of(),
                            hits
                    );
                }
            } catch (Exception ex) {
                log.warn("混合检索调试失败，自动降级 DB 关键词打分: kbId={}, err={}", req.kbId(), ex.getMessage());
            }
        }

        List<DebugHitVO> fallbackHits = fallbackDbDebug(tenantId, req.kbId(), req.query(), topK, vecW, bmW, rerank, threshold);
        return new DebugRespVO(
                base.getId(),
                base.getName(),
                "DB_FALLBACK",
                topK,
                rerank,
                threshold,
                System.currentTimeMillis() - start,
                List.of(),
                fallbackHits
        );
    }

    private List<DebugHitVO> fallbackDbDebug(long tenantId,
                                             long kbId,
                                             String query,
                                             int topK,
                                             double vecW,
                                             double bmW,
                                             boolean rerank,
                                             double threshold) {
        List<KbDocument> docs = documentMapper.selectInsightDocs(tenantId, List.of(kbId), null);
        if (docs.isEmpty()) {
            return List.of();
        }
        List<String> tokens = extractTokens(query);
        List<DebugHitVO> scored = new ArrayList<>();

        for (KbDocument doc : docs) {
            List<KbChunk> chunks = chunkMapper.selectByDoc(tenantId, doc.getId());
            for (KbChunk chunk : chunks) {
                String content = chunk.getContent();
                if (!StringUtils.hasText(content)) {
                    continue;
                }
                double bm25 = computeMatchRatio(content + " " + doc.getTitle(), tokens);
                if (bm25 <= 0.0) {
                    continue;
                }
                double vec = Math.min(1.0, bm25 * 0.85);
                double rrf = round4((vec * vecW + bm25 * bmW) / Math.max(0.01, vecW + bmW));
                double rr = rerank ? round4(Math.min(1.0, rrf * 1.05)) : 0.0;
                double finalScore = rerank ? rr : rrf;
                if (rerank && finalScore < threshold) {
                    continue;
                }
                scored.add(new DebugHitVO(
                        chunk.getId(),
                        doc.getId(),
                        doc.getTitle(),
                        content,
                        round4(vec),
                        round4(bm25),
                        rrf,
                        rr,
                        finalScore,
                        "DB_FALLBACK"
                ));
            }
        }
        scored.sort(Comparator.comparingDouble(DebugHitVO::finalScore).reversed());
        return scored.stream().limit(topK).toList();
    }

    private List<String> extractTokens(String query) {
        List<String> list = new ArrayList<>();
        Matcher m = TOKEN_PATTERN.matcher(query.trim());
        while (m.find()) {
            list.add(m.group().toLowerCase(Locale.ROOT));
        }
        if (list.isEmpty() && StringUtils.hasText(query)) {
            list.add(query.trim().toLowerCase(Locale.ROOT));
        }
        return list;
    }

    private double computeMatchRatio(String text, List<String> tokens) {
        String lower = text.toLowerCase(Locale.ROOT);
        int hits = 0;
        for (String tk : tokens) {
            if (lower.contains(tk)) {
                hits++;
            }
        }
        return tokens.isEmpty() ? 0.0 : (double) hits / tokens.size();
    }

    private static int clampInt(Integer v, int def, int min, int max) {
        return v == null ? def : Math.max(min, Math.min(v, max));
    }

    private static double clampDouble(Double v, double def, double min, double max) {
        return v == null ? def : Math.max(min, Math.min(v, max));
    }

    private static double round4(double v) {
        return Math.round(v * 10000.0) / 10000.0;
    }
}
