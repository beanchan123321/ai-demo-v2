package com.aidemo.api.kb.retrieval.pipeline;

import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.service.KbBaseService;
import com.aidemo.api.kb.common.org.OrgScopeService;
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

    private static final Pattern HAN_SPAN_PATTERN = Pattern.compile("[\\p{IsHan}]+|[A-Za-z0-9_-]{2,24}");

    private final KbBaseService kbBaseService;
    private final KbRetrievalService retrievalService;
    private final KbDocumentMapper documentMapper;
    private final KbChunkMapper chunkMapper;
    private final IngestionProperties properties;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private OrgScopeService orgScopeService;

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
            Long kbId,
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

    private record DebugOptions(int topK, double vecW, double bmW, boolean rerank, double threshold) {}

    public DebugRespVO debug(DebugReq req) {
        long start = System.currentTimeMillis();
        long tenantId = TenantContext.tenantId();
        if (req.kbId() == null) {
            return debugAllVisibleBases(tenantId, req, start);
        }
        KbBase base = kbBaseService.get(req.kbId());

        DebugOptions opts = new DebugOptions(
                clampInt(req.topK(), base.getRagTopK() != null ? base.getRagTopK() : 5, 1, 20),
                clampDouble(req.vectorWeight(), base.getRagVectorWeight() != null ? base.getRagVectorWeight() : 0.60, 0.0, 1.0),
                clampDouble(req.bm25Weight(), base.getRagBm25Weight() != null ? base.getRagBm25Weight() : 0.40, 0.0, 1.0),
                req.rerankEnabled() != null ? req.rerankEnabled() : !Boolean.FALSE.equals(base.getRagRerankEnabled()),
                clampDouble(req.rerankThreshold(), base.getRagRerankThreshold() != null ? base.getRagRerankThreshold() : 0.35, 0.0, 1.0));

        DebugRespVO hybridResp = tryHybridDebug(tenantId, base, req.query(), opts, start);
        if (hybridResp != null) {
            return hybridResp;
        }

        List<DebugHitVO> fallbackHits = fallbackDbDebug(tenantId, req.kbId(), req.query(), opts);
        return new DebugRespVO(
                base.getId(), base.getName(), "DB_FALLBACK",
                opts.topK(), opts.rerank(), opts.threshold(),
                System.currentTimeMillis() - start, List.of(), fallbackHits);
    }

    private DebugRespVO debugAllVisibleBases(long tenantId, DebugReq req, long start) {
        int topK = clampInt(req.topK(), 5, 1, 20);
        double vecW = clampDouble(req.vectorWeight(), 0.60, 0.0, 1.0);
        double bmW = clampDouble(req.bm25Weight(), 0.40, 0.0, 1.0);
        boolean rerank = Boolean.TRUE.equals(req.rerankEnabled());
        double threshold = clampDouble(req.rerankThreshold(), 0.35, 0.0, 1.0);
        DebugOptions opts = new DebugOptions(topK, vecW, bmW, rerank, threshold);
        if (properties.getEs().isEnabled() || properties.getMilvus().isEnabled()) {
            try {
                RetrievalDtos.RetrievalContext ctx = retrievalService.retrieve(
                        tenantId, TenantContext.aclRoles(), null, null, req.query().trim());
                List<DebugHitVO> hits = collectHybridAndWikiHits(tenantId, ctx, opts);
                if (!hits.isEmpty()) {
                    return new DebugRespVO(
                            null, "全部可见空间", "HYBRID",
                            opts.topK(), opts.rerank(), opts.threshold(),
                            System.currentTimeMillis() - start,
                            ctx.getGraphPaths() != null ? ctx.getGraphPaths() : List.of(),
                            hits);
                }
            } catch (Exception ex) {
                log.warn("全空间混合检索调试失败，自动降级 DB 关键词打分: err={}", ex.getMessage());
            }
        }
        List<Long> visibleIds = kbBaseService.visibleBaseIds(tenantId);
        if (visibleIds == null || visibleIds.isEmpty()) {
            return new DebugRespVO(null, "全部可见空间", "DB_FALLBACK", topK, rerank, threshold,
                    System.currentTimeMillis() - start, List.of(), List.of());
        }
        List<DebugHitVO> merged = new ArrayList<>();
        for (Long id : visibleIds) {
            merged.addAll(fallbackDbDebug(tenantId, id, req.query(), opts));
        }
        merged.sort(Comparator.comparingDouble(DebugHitVO::finalScore).reversed());
        return new DebugRespVO(null, "全部可见空间", "DB_FALLBACK", topK, rerank, threshold,
                System.currentTimeMillis() - start, List.of(), merged.stream().limit(topK).toList());
    }

    private DebugRespVO tryHybridDebug(long tenantId, KbBase base, String query, DebugOptions opts, long start) {
        if (!properties.getEs().isEnabled() && !properties.getMilvus().isEnabled()) {
            return null;
        }
        try {
            RetrievalDtos.RetrievalContext ctx = retrievalService.retrieve(
                    tenantId, TenantContext.aclRoles(), base.getId(), null, query.trim());
            List<DebugHitVO> hits = collectHybridAndWikiHits(tenantId, ctx, opts);
            if (hits.isEmpty()) {
                return null;
            }
            return new DebugRespVO(
                    base.getId(), base.getName(), "HYBRID",
                    opts.topK(), opts.rerank(), opts.threshold(),
                    System.currentTimeMillis() - start,
                    ctx.getGraphPaths() != null ? ctx.getGraphPaths() : List.of(),
                    hits);
        } catch (Exception ex) {
            log.warn("混合检索调试失败，自动降级 DB 关键词打分: kbId={}, err={}", base.getId(), ex.getMessage());
            return null;
        }
    }

    private List<DebugHitVO> collectHybridAndWikiHits(long tenantId, RetrievalDtos.RetrievalContext ctx, DebugOptions opts) {
        List<DebugHitVO> hits = new ArrayList<>();
        if (ctx == null) {
            return hits;
        }
        if (ctx.getWikiHits() != null) {
            for (var wh : ctx.getWikiHits()) {
                if (hits.size() >= opts.topK()) {
                    break;
                }
                double s = round4(wh.score());
                if (!opts.rerank() || s >= opts.threshold()) {
                    hits.add(new DebugHitVO(
                            null, wh.wikiId(), wh.title(), wh.summary(),
                            0.0, s, s, opts.rerank() ? s : 0.0, s, "WIKI_TIER1"));
                }
            }
        }
        if (ctx.getMergedPassages() != null && !ctx.getMergedPassages().isEmpty() && hits.size() < opts.topK()) {
            List<DebugHitVO> chunkHits = collectHybridHits(tenantId, ctx.getMergedPassages(), opts);
            for (var ch : chunkHits) {
                if (hits.size() >= opts.topK()) {
                    break;
                }
                hits.add(ch);
            }
        }
        return hits;
    }

    private List<DebugHitVO> collectHybridHits(long tenantId, List<RetrievalDtos.MergedPassage> passages, DebugOptions opts) {
        List<DebugHitVO> hits = new ArrayList<>();
        java.util.Map<Long, String> docTitleCache = new java.util.HashMap<>();
        int idx = 0;
        for (var mp : passages) {
            if (hits.size() >= opts.topK()) {
                break;
            }
            double baseScore = Math.max(0.1, 0.95 - idx * 0.08);
            idx++;
            double finalScore = round4(baseScore);
            if (!opts.rerank() || finalScore >= opts.threshold()) {
                Long cid = mp.chunkIds() != null && !mp.chunkIds().isEmpty() ? mp.chunkIds().getFirst() : null;
                String docTitle = resolveDocTitle(tenantId, mp.docId(), docTitleCache);
                hits.add(new DebugHitVO(
                        cid, mp.docId(), docTitle, mp.text(),
                        round4(baseScore * opts.vecW()), round4(baseScore * opts.bmW()),
                        finalScore, opts.rerank() ? finalScore : 0.0, finalScore, "HYBRID"));
            }
        }
        return hits;
    }

    private String resolveDocTitle(long tenantId, long docId, java.util.Map<Long, String> cache) {
        return cache.computeIfAbsent(docId, id -> {
            KbDocument doc = documentMapper.selectById(tenantId, id);
            if (doc != null && doc.getTitle() != null && !doc.getTitle().isBlank()) {
                return doc.getTitle().trim();
            }
            return "知识文档";
        });
    }

    private List<DebugHitVO> fallbackDbDebug(long tenantId, long kbId, String query, DebugOptions opts) {
        List<KbDocument> docs = documentMapper.selectInsightDocs(tenantId, List.of(kbId), null);
        if (orgScopeService != null && TenantContext.get() != null && !docs.isEmpty()) {
            OrgScopeService.UserOrgScope scope = orgScopeService.resolveScope(
                    TenantContext.userId(), TenantContext.aclRoles());
            docs = docs.stream().filter(d -> orgScopeService.isDocReadable(d, scope)).toList();
        }
        if (docs.isEmpty()) {
            return List.of();
        }
        List<String> tokens = extractTokens(query);
        List<DebugHitVO> scored = new ArrayList<>();
        for (KbDocument doc : docs) {
            for (KbChunk chunk : chunkMapper.selectByDoc(tenantId, doc.getId())) {
                DebugHitVO hit = scoreChunkForDebug(doc, chunk, tokens, opts);
                if (hit != null) {
                    scored.add(hit);
                }
            }
        }
        scored.sort(Comparator.comparingDouble(DebugHitVO::finalScore).reversed());
        return scored.stream().limit(opts.topK()).toList();
    }

    private DebugHitVO scoreChunkForDebug(KbDocument doc, KbChunk chunk, List<String> tokens, DebugOptions opts) {
        String content = chunk.getContent();
        if (!StringUtils.hasText(content)) {
            return null;
        }
        double bm25 = computeMatchRatio(content + " " + doc.getTitle(), tokens);
        if (bm25 <= 0.0) {
            return null;
        }
        double vec = Math.min(1.0, bm25 * 0.85);
        double rrf = round4((vec * opts.vecW() + bm25 * opts.bmW()) / Math.max(0.01, opts.vecW() + opts.bmW()));
        double rr = opts.rerank() ? round4(Math.min(1.0, rrf * 1.05)) : 0.0;
        double finalScore = opts.rerank() ? rr : rrf;
        if (opts.rerank() && finalScore < opts.threshold()) {
            return null;
        }
        return new DebugHitVO(
                chunk.getId(), doc.getId(), doc.getTitle(), content,
                round4(vec), round4(bm25), rrf, rr, finalScore, "DB_FALLBACK");
    }

    private List<String> extractTokens(String query) {
        String target = query.trim();
        List<String> list = new ArrayList<>();
        Matcher m = HAN_SPAN_PATTERN.matcher(target);
        while (m.find()) {
            String seg = m.group();
            if (seg.length() >= 2 && Character.UnicodeScript.of(seg.charAt(0)) == Character.UnicodeScript.HAN) {
                for (int i = 0; i <= seg.length() - 2; i++) {
                    String bi = seg.substring(i, i + 2);
                    if (!list.contains(bi)) {
                        list.add(bi);
                    }
                }
            } else {
                String lower = seg.toLowerCase(Locale.ROOT);
                if (!list.contains(lower)) {
                    list.add(lower);
                }
            }
        }
        if (list.isEmpty() && StringUtils.hasText(target)) {
            list.add(target.toLowerCase(Locale.ROOT));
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
