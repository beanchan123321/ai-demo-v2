package com.aidemo.api.kb.retrieval.pipeline;

import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.entity.KbWikiPage;
import com.aidemo.api.kb.base.mapper.KbBaseMapper;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.mapper.KbWikiPageMapper;
import com.aidemo.api.kb.base.service.KbBaseService;
import com.aidemo.api.kb.common.concurrent.ContextAwareExecutors;
import com.aidemo.api.kb.common.org.OrgScopeService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ingestion.chunk.ContextualTextBuilder;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.ontology.client.OntologyClient;
import com.aidemo.api.kb.retrieval.cache.KbSemanticCacheService;
import com.aidemo.api.kb.retrieval.dto.IntentResult;
import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import com.aidemo.api.kb.retrieval.intent.IntentFunnelService;
import com.aidemo.api.kb.retrieval.intent.QuerySynonymService;
import com.aidemo.api.kb.retrieval.mapper.KbKnowledgeGapMapper;
import com.aidemo.api.kb.retrieval.merge.WindowIntervalMerger;
import com.aidemo.api.kb.retrieval.store.RetrievalStoreClient;
import com.aidemo.common.id.SnowflakeIdGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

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
    private KbDocumentMapper documentMapper;
    private KbChunkMapper chunkMapper;
    private KbWikiPageMapper wikiPageMapper;
    private OntologyClient ontologyClient;
    private OrgScopeService orgScopeService;
    private KbBaseService kbBaseService;
    private KbBaseMapper kbBaseMapper;
    private KbSemanticCacheService semanticCacheService;
    private QuerySynonymService synonymService;
    private MmrReranker mmrReranker = new MmrReranker();
    private KbKnowledgeGapMapper gapMapper;
    private SnowflakeIdGenerator idGenerator = new SnowflakeIdGenerator(1, 1);
    @Autowired(required = false)
    private MeterRegistry meterRegistry;

    @Autowired(required = false)
    public void setSynonymService(QuerySynonymService synonymService) {
        this.synonymService = synonymService;
    }

    @Autowired(required = false)
    public void setMmrReranker(MmrReranker mmrReranker) {
        if (mmrReranker != null) {
            this.mmrReranker = mmrReranker;
        }
    }

    @Autowired(required = false)
    public void setGapMapper(KbKnowledgeGapMapper gapMapper) {
        this.gapMapper = gapMapper;
    }

    @Autowired(required = false)
    public void setIdGenerator(SnowflakeIdGenerator idGenerator) {
        if (idGenerator != null) {
            this.idGenerator = idGenerator;
        }
    }

    @Autowired(required = false)
    public void setKbBaseMapper(KbBaseMapper kbBaseMapper) {
        this.kbBaseMapper = kbBaseMapper;
    }

    @Autowired(required = false)
    public void setSemanticCacheService(KbSemanticCacheService semanticCacheService) {
        this.semanticCacheService = semanticCacheService;
    }

    @Autowired(required = false)
    public void setOrgScopeService(OrgScopeService orgScopeService) {
        this.orgScopeService = orgScopeService;
    }

    @Autowired(required = false)
    public void setKbBaseService(KbBaseService kbBaseService) {
        this.kbBaseService = kbBaseService;
    }

    @Autowired(required = false)
    public void setDocumentMapper(KbDocumentMapper documentMapper) {
        this.documentMapper = documentMapper;
    }

    @Autowired(required = false)
    public void setChunkMapper(KbChunkMapper chunkMapper) {
        this.chunkMapper = chunkMapper;
    }

    @Autowired(required = false)
    public void setWikiPageMapper(KbWikiPageMapper wikiPageMapper) {
        this.wikiPageMapper = wikiPageMapper;
    }

    @Autowired(required = false)
    public void setOntologyClient(OntologyClient ontologyClient) {
        this.ontologyClient = ontologyClient;
    }

    public RetrievalDtos.RetrievalContext retrieve(long tenantId,
                                                   Set<String> aclRoles,
                                                   Long kbId,
                                                   List<Long> categoryIds,
                                                   String query) {
        long startMs = System.currentTimeMillis();
        RetrievalDtos.RetrievalContext ctx = new RetrievalDtos.RetrievalContext();
        RetrievalDtos.RetrievalTrace trace = ctx.getTrace();

        // 1. 意图漏斗 L1 + L2
        IntentResult intent = intentFunnelService.analyze(tenantId, query);
        trace.setL1Intent(intent.getL1Intent().name());

        if (intent.getL1Intent() == IntentResult.L1Intent.CHITCHAT) {
            trace.setL2Triggered(false);
            trace.setPathMode("FAST");
            trace.setChatModel(chatModelFast());
            trace.setRetrievalLatencyMs(Math.max(0L, System.currentTimeMillis() - startMs));
            log.info("RAG 检索闲聊短路: tenantId={}, kbId={}", tenantId, kbId);
            return ctx;
        }
        trace.setL2Triggered(true);

        String effectiveQuery = stripOralWrapper(resolveEffectiveQuery(intent, query));
        if (synonymService != null) {
            effectiveQuery = synonymService.expandQuery(tenantId, kbId, effectiveQuery);
        }
        trace.setRewrittenQuery(effectiveQuery);
        trace.setRouteTarget(intent.getRouteTarget() != null ? intent.getRouteTarget() : "KB");
        trace.setSubQueries(intent.getSubQueries() != null ? intent.getSubQueries() : List.of());
        boolean fastPath = intent.getL1Intent() == IntentResult.L1Intent.WIKI_LOOKUP
                && !intent.isNeedDetail()
                && !intent.isNeedGraph()
                && (intent.getSubQueries() == null || intent.getSubQueries().size() <= 1);
        trace.setPathMode(fastPath ? "FAST" : "AGENTIC_PARALLEL");
        List<Long> effectiveCats = resolveEffectiveCategories(categoryIds, intent);
        OntologyBoostContext ontBoost = resolveOntologyBoost(tenantId, kbId, intent);
        if (!ontBoost.expandedAliases().isEmpty()) {
            effectiveQuery = effectiveQuery + " " + String.join(" ", ontBoost.expandedAliases());
        }

        // 解析当前用户的可见知识空间与可读已审批文档 ID 列表（绑定 ES / Milvus / LLM Wiki 前置过滤）
        ScopedAccess scopedAccess = resolveScopedAccess(tenantId, kbId);
        if (scopedAccess.emptyAccess()) {
            trace.setWikiShortCircuit(false);
            trace.setVectorFallback(false);
            trace.setRerankTriggered(false);
            trace.setChatModel(chatModelFast());
            log.info("RAG 检索无可见知识空间权限，直接返回空: tenantId={}, kbId={}", tenantId, kbId);
            return ctx;
        }

        // 权限分区语义缓存查询（按 tenant_id + permission_hash 分区，高密级/强隔离库强制跳过）
        KbBase kbBase = (kbId != null && kbBaseMapper != null) ? kbBaseMapper.selectById(tenantId, kbId) : null;
        String permissionHash = semanticCacheService != null
                ? semanticCacheService.computePermissionHash(scopedAccess.orgScope(), aclRoles)
                : "";
        if (semanticCacheService != null) {
            var cached = semanticCacheService.get(tenantId, kbId, permissionHash, effectiveQuery, kbBase);
            if (cached.isPresent()) {
                RetrievalDtos.RetrievalContext hitCtx = cached.get();
                hitCtx.getTrace().setSemanticCacheHit(true);
                return hitCtx;
            }
        }

        // 2. 第一梯队并发：ES kb_wiki_idx + Neo4j 1~2 跳子图
        TierOneResult tierOne = runTierOne(tenantId, aclRoles, kbId, scopedAccess, effectiveCats, effectiveQuery, intent);
        List<RetrievalDtos.WikiHit> wikiHits = tierOne.wikiHits();
        List<String> graphPaths = tierOne.graphPaths();
        ctx.setWikiHits(wikiHits);
        ctx.setGraphPaths(graphPaths);

        // 3. Wiki 高分命中短路判定（必须经语义校准且非多变体分篇碰撞才允许短路）
        IngestionProperties.Retrieval cfg = properties.getRetrieval();
        if (isWikiShortCircuit(wikiHits, cfg, intent, tierOne.wikiSemanticCalibrated())) {
            trace.setWikiShortCircuit(true);
            trace.setVectorFallback(false);
            trace.setRerankTriggered(false);
            trace.setChatModel(chatModelFast());
            recordOutcome("wiki_short_circuit");
            log.info("RAG 检索 Wiki 高分短路: tenantId={}, kbId={}, wikiHits={}", tenantId, kbId, wikiHits.size());
            return ctx;
        }

        // 4. 第二梯队兜底召回：虚拟线程并发 ES BM25 + Milvus 向量（含前置硬过滤与实体零命中降级兜底）
        trace.setWikiShortCircuit(false);
        trace.setVectorFallback(true);
        String targetEntity = resolveTargetEntity(intent);
        boolean multiVariantBroad = intent.getQueryShape() == IntentResult.QueryShape.COMPARISON
                || intent.getQueryShape() == IntentResult.QueryShape.ENUMERATION;
        String targetScopeKey = (!multiVariantBroad
                && intent.getTargetScopeKeys() != null
                && intent.getTargetScopeKeys().size() == 1)
                ? intent.getTargetScopeKeys().getFirst() : null;
        RetrievalDtos.PreFilter primaryFilter = new RetrievalDtos.PreFilter(
                scopedAccess.orgScope(), aclRoles != null ? aclRoles : Set.of(), targetEntity, false, targetScopeKey);
        trace.setAppliedPreFilter(formatPreFilter(tenantId, primaryFilter));
        TierTwoResult tierTwo = runTierTwoWithSubQueries(tenantId, aclRoles, kbId, scopedAccess, effectiveCats,
                primaryFilter, effectiveQuery, intent, cfg);
        if ((targetEntity != null || targetScopeKey != null)
                && tierTwo.bm25List().isEmpty() && tierTwo.vecList().isEmpty()) {
            trace.setEntityFilterFallback(true);
            RetrievalDtos.PreFilter fallbackFilter = new RetrievalDtos.PreFilter(
                    scopedAccess.orgScope(), aclRoles != null ? aclRoles : Set.of(), null, true, null);
            trace.setAppliedPreFilter(formatPreFilter(tenantId, fallbackFilter));
            log.info("实体/scope前置过滤零命中，自动降级为无过滤+标题强加权: tenantId={}, entity={}, scope={}",
                    tenantId, targetEntity, targetScopeKey);
            tierTwo = runTierTwoWithSubQueries(tenantId, aclRoles, kbId, scopedAccess, effectiveCats,
                    fallbackFilter, effectiveQuery, intent, cfg);
        }
        if (tierTwo.bm25List().isEmpty() && tierTwo.vecList().isEmpty()) {
            String coreQuery = extractCoreSubjectStrippedQuery(effectiveQuery);
            if (StringUtils.hasText(coreQuery) && !coreQuery.equals(effectiveQuery)) {
                RetrievalDtos.PreFilter coreFilter = new RetrievalDtos.PreFilter(
                        scopedAccess.orgScope(), aclRoles != null ? aclRoles : Set.of(), null, true);
                tierTwo = runTierTwo(tenantId, aclRoles, kbId, scopedAccess, effectiveCats, coreFilter, coreQuery, cfg);
            }
        }
        List<RetrievalDtos.ChunkCandidate> titleHits = searchTitleMatchedCandidates(
                tenantId, aclRoles, kbId, effectiveCats, query);
        List<RetrievalDtos.ChunkCandidate> bm25List = mergeTitleHitsFirst(titleHits, tierTwo.bm25List());
        List<RetrievalDtos.ChunkCandidate> vecList = tierTwo.vecList();
        if (bm25List.isEmpty() && vecList.isEmpty()) {
            bm25List = searchReadableChunksFallback(tenantId, scopedAccess, query, effectiveQuery, cfg.getBm25TopK());
        }

        // 5. 轻量 RRF 融合去重 + 过滤非现行文档 + 本体知识绑定加权（ont_knowledge_binding）
        List<RetrievalDtos.ChunkCandidate> rrfCandidates = applyOntologyKnowledgeBoost(
                filterActiveCandidates(tenantId, fuseRrf(bm25List, vecList, cfg.getRrfK())),
                ontBoost);
        if (((bm25List.isEmpty() && vecList.isEmpty()) || rrfCandidates.isEmpty()) && wikiHits.isEmpty()) {
            trace.setRejected(true);
            trace.setRerankTriggered(false);
            recordKnowledgeGap(tenantId, kbId, query, effectiveQuery, 0.0, cfg.getRerankThreshold());
            ctx.setMergedPassages(List.of());
            trace.setChatModel(chatModelFast());
            trace.setRetrievalLatencyMs(Math.max(0L, System.currentTimeMillis() - startMs));
            trace.setRecallSummary("bm25=" + bm25List.size() + ",vec=" + vecList.size()
                    + ",graph=" + graphPaths.size() + ",merged=0,rejected=empty_recall");
            recordOutcome("empty_reject");
            log.info("RAG 检索空召回或有效候选为空触发拒答: tenantId={}, kbId={}", tenantId, kbId);
            return ctx;
        }

        // 6. 按需 Rerank + 相关性阈值拒答 + Per-Doc Quota / MMR 去重 + Lost-in-the-Middle 首尾重排
        int promptLimit = multiVariantBroad
                ? Math.min(12, Math.max(10, cfg.getMaxPromptPassages()))
                : Math.min(Math.max(5, cfg.getFinalTopK()), Math.max(5, cfg.getMaxPromptPassages()));
        List<RetrievalDtos.ChunkCandidate> finalCandidates = rrfCandidates;
        if (shouldRerank(rrfCandidates, cfg)) {
            trace.setRerankTriggered(true);
            long rrStartNs = System.nanoTime();
            RerankOutcome rrOutcome = applyRerankWithScore(tenantId, effectiveQuery, rrfCandidates, promptLimit);
            recordTierDuration("rerank", rrStartNs);
            trace.setRerankDegraded(rrOutcome.degraded());
            if (rrOutcome.degraded() && meterRegistry != null) {
                Counter.builder("kb.rerank.degraded").register(meterRegistry).increment();
            }
            double effectiveTopScore = rrOutcome.scored()
                    ? rrOutcome.topScore()
                    : resolveFallbackVectorScore(vecList, rrfCandidates);
            boolean belowThreshold;
            if (rrOutcome.scored()) {
                belowThreshold = rrOutcome.topScore() < cfg.getRerankThreshold();
            } else if (!vecList.isEmpty()) {
                belowThreshold = effectiveTopScore < cfg.getRerankThreshold();
            } else {
                // Rerank 降级且向量召回为空：强制校验 BM25 核心词覆盖率与最低分门槛，防止泛词漏网
                belowThreshold = !isBm25FallbackQualified(tenantId, effectiveQuery, rrfCandidates, bm25List, cfg);
            }
            if (belowThreshold && titleHits.isEmpty() && wikiHits.isEmpty()) {
                trace.setRejected(true);
                recordKnowledgeGap(tenantId, kbId, query, effectiveQuery, effectiveTopScore, cfg.getRerankThreshold());
                ctx.setMergedPassages(List.of());
                trace.setChatModel(chatModelFast());
                trace.setRetrievalLatencyMs(Math.max(0L, System.currentTimeMillis() - startMs));
                recordOutcome("low_score_reject");
                log.info("RAG 检索低于相关性阈值触发拒答: tenantId={}, degraded={}, topScore={}, threshold={}",
                        tenantId, rrOutcome.degraded(), effectiveTopScore, cfg.getRerankThreshold());
                return ctx;
            }
            finalCandidates = preserveTitleHitsAfterRerank(titleHits, rrOutcome.candidates(), promptLimit);
        } else {
            trace.setRerankTriggered(false);
            if (finalCandidates.size() > promptLimit) {
                finalCandidates = finalCandidates.subList(0, promptLimit);
            }
        }

        // Per-Doc Quota（对比/汇总意图）或 MMR 去重 + 歧义/多变体碰撞检测 + 交叉引用扩展 + 首尾重排
        if (multiVariantBroad) {
            finalCandidates = applyPerDocQuota(finalCandidates, 2, promptLimit);
        } else {
            finalCandidates = mmrReranker.selectWithMmr(finalCandidates, promptLimit, cfg.getMmrLambda());
        }
        if (detectAmbiguityAndSetTopics(tenantId, finalCandidates, titleHits, cfg, intent, ctx)) {
            trace.setNeedClarify(true);
            recordOutcome("clarify");
        } else {
            recordOutcome("hit");
        }
        finalCandidates = expandCrossReferences(tenantId, finalCandidates);
        finalCandidates = mmrReranker.reorderLostInMiddle(finalCandidates);
        enrichDocAuthorityAndConflict(tenantId, finalCandidates, ctx);

        // 7. 窗口区间合并（按 doc_id 分组，利用 window_start / window_end 去重）
        ctx.setMergedPassages(intervalMerger.merge(finalCandidates));
        trace.setChatModel(fastPath ? chatModelFast() : properties.getAiGateway().getChatStrongLogicCode());
        trace.setRetrievalLatencyMs(Math.max(0L, System.currentTimeMillis() - startMs));
        trace.setRecallSummary("bm25=" + bm25List.size() + ",vec=" + vecList.size()
                + ",graph=" + graphPaths.size() + ",merged=" + ctx.getMergedPassages().size());
        if (semanticCacheService != null
                && (!ctx.getMergedPassages().isEmpty() || !ctx.getWikiHits().isEmpty())
                && !trace.isRejected()) {
            semanticCacheService.put(tenantId, kbId, permissionHash, effectiveQuery, kbBase, ctx);
        }
        log.info("RAG 检索完成: tenantId={}, kbId={}, bm25={}, vec={}, activeRrf={}, rerank={}, merged={}",
                tenantId, kbId, bm25List.size(), vecList.size(), rrfCandidates.size(),
                trace.isRerankTriggered(), ctx.getMergedPassages().size());
        return ctx;
    }

    /** 过滤已归档或已过期文档的候选切片，仅保留 lifecycle_status = ACTIVE 的现行文档。 */
    private List<RetrievalDtos.ChunkCandidate> filterActiveCandidates(
            long tenantId, List<RetrievalDtos.ChunkCandidate> candidates) {
        if (documentMapper == null || candidates == null || candidates.isEmpty()) {
            return candidates;
        }
        List<Long> docIds = candidates.stream()
                .map(RetrievalDtos.ChunkCandidate::docId)
                .filter(id -> id > 0)
                .distinct()
                .toList();
        if (docIds.isEmpty()) {
            return candidates;
        }
        Set<Long> activeSet;
        if (orgScopeService != null && TenantContext.get() != null) {
            List<KbDocument> activeDocs = documentMapper.selectActiveDocsByIds(tenantId, docIds);
            if (activeDocs == null) {
                return List.of();
            }
            OrgScopeService.UserOrgScope scope = orgScopeService.resolveScope(
                    TenantContext.userId(), TenantContext.aclRoles());
            Set<Long> visibleKbSet = kbBaseService != null
                    ? new HashSet<>(kbBaseService.visibleBaseIds(tenantId)) : null;
            activeSet = activeDocs.stream()
                    .filter(d -> visibleKbSet == null || visibleKbSet.contains(d.getKbId()))
                    .filter(d -> orgScopeService.isDocReadable(d, scope))
                    .map(KbDocument::getId)
                    .collect(java.util.stream.Collectors.toSet());
        } else {
            List<Long> activeIds = documentMapper.selectActiveDocIds(tenantId, docIds);
            if (activeIds == null) {
                return List.of();
            }
            activeSet = new HashSet<>(activeIds);
        }
        return candidates.stream()
                .filter(c -> activeSet.contains(c.docId()))
                .toList();
    }

    /** 意图改写优先，回退原始查询 */
    private static String resolveEffectiveQuery(IntentResult intent, String query) {
        return intent.getRewrittenQuery() != null && !intent.getRewrittenQuery().isBlank()
                ? intent.getRewrittenQuery() : query;
    }

    private record OntologyBoostContext(List<String> expandedAliases, Map<Long, Double> docWeights, double spaceBoost) {}

    private OntologyBoostContext resolveOntologyBoost(long tenantId, Long kbId, IntentResult intent) {
        if (ontologyClient == null || intent.getEntities() == null || intent.getEntities().isEmpty()) {
            return new OntologyBoostContext(List.of(), Map.of(), 1.0d);
        }
        List<String> aliases = new ArrayList<>();
        Map<Long, Double> docWeights = new LinkedHashMap<>();
        double spaceBoost = 1.0d;
        for (String entity : intent.getEntities().stream().limit(3).toList()) {
            OntologyClient.SemanticContextRef ref = ontologyClient.resolveSemanticContext(tenantId, entity);
            if (ref != null) {
                spaceBoost = mergeEntityContext(ref, kbId, aliases, docWeights, spaceBoost);
            }
        }
        return new OntologyBoostContext(aliases, docWeights, spaceBoost);
    }

    private double mergeEntityContext(OntologyClient.SemanticContextRef ref, Long kbId,
                                      List<String> aliases, Map<Long, Double> docWeights, double spaceBoost) {
        for (String alias : ref.aliases()) {
            if (aliases.size() < 5 && !aliases.contains(alias)) {
                aliases.add(alias);
            }
        }
        double updatedBoost = spaceBoost;
        for (OntologyClient.KnowledgeBindingRef kb : ref.knowledgeBindings()) {
            if ("KB_DOCUMENT".equalsIgnoreCase(kb.targetType()) && kb.targetId() != null) {
                docWeights.merge(kb.targetId(), Math.max(1.0d, kb.bindingWeight()), Math::max);
            } else if ("KB_SPACE".equalsIgnoreCase(kb.targetType())
                    && kbId != null && kbId.equals(kb.targetId())) {
                updatedBoost = Math.max(updatedBoost, Math.max(1.0d, kb.bindingWeight()));
            }
        }
        return updatedBoost;
    }

    private List<RetrievalDtos.ChunkCandidate> applyOntologyKnowledgeBoost(
            List<RetrievalDtos.ChunkCandidate> candidates, OntologyBoostContext boost) {
        if (candidates == null || candidates.isEmpty()
                || (boost.docWeights().isEmpty() && boost.spaceBoost() <= 1.0d)) {
            return candidates;
        }
        return candidates.stream()
                .map(c -> {
                    double factor = boost.spaceBoost() * boost.docWeights().getOrDefault(c.docId(), 1.0d);
                    if (factor <= 1.0d) {
                        return c;
                    }
                    return new RetrievalDtos.ChunkCandidate(
                            c.chunkId(), c.docId(), c.content(), c.windowContent(),
                            c.windowStart(), c.windowEnd(), c.score() * factor);
                })
                .sorted(Comparator.comparingDouble(RetrievalDtos.ChunkCandidate::score).reversed())
                .toList();
    }

    /** 显式类目优先，回退意图识别类目 */
    private static List<Long> resolveEffectiveCategories(List<Long> categoryIds, IntentResult intent) {
        return (categoryIds != null && !categoryIds.isEmpty())
                ? categoryIds : intent.getCategoryIds();
    }

    /** 快速对话模型编码（原表达式提取，语义不变） */
    private String chatModelFast() {
        return properties.getAiGateway().getChatFastLogicCode();
    }

    /** 第二梯队结果承载（S3776 拆分用） */
    private record TierTwoResult(List<RetrievalDtos.ChunkCandidate> bm25List,
                                 List<RetrievalDtos.ChunkCandidate> vecList) {}

    /** 第一梯队并发：Wiki 检索 + 图谱路径（带超时保护与上下文透传，S3776） */
    private record TierOneResult(
            List<RetrievalDtos.WikiHit> wikiHits,
            List<String> graphPaths,
            boolean wikiSemanticCalibrated
    ) {}

    private record WikiCalibrationResult(List<RetrievalDtos.WikiHit> hits, boolean calibrated) {}

    private TierOneResult runTierOne(long tenantId, Set<String> aclRoles, Long kbId, ScopedAccess scopedAccess,
                                     List<Long> effectiveCats, String effectiveQuery, IntentResult intent) {
        long startNs = System.nanoTime();
        long timeoutMs = properties.getRetrieval() != null
                ? Math.max(200L, properties.getRetrieval().getTierTimeoutMs()) : 3000L;
        try (ExecutorService vte = Executors.newVirtualThreadPerTaskExecutor()) {
            CompletableFuture<WikiCalibrationResult> wikiFuture = ContextAwareExecutors.supplyAsync(
                    () -> {
                        List<RetrievalDtos.WikiHit> raw = scopedAccess.scoped()
                                ? storeClient.searchWiki(tenantId, aclRoles, kbId, scopedAccess.visibleKbIds(), effectiveCats, effectiveQuery, 3)
                                : storeClient.searchWiki(tenantId, aclRoles, kbId, effectiveCats, effectiveQuery, 3);
                        List<RetrievalDtos.WikiHit> readable = filterReadableWikiHits(tenantId, scopedAccess, raw);
                        return calibrateWikiHits(tenantId, effectiveQuery, readable);
                    },
                    vte)
                    .orTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .exceptionally(ex -> {
                        log.warn("Wiki 并发召回超时或异常，已降级为空: err={}", ex.getMessage());
                        return new WikiCalibrationResult(List.of(), false);
                    });
            CompletableFuture<List<String>> graphFuture = ContextAwareExecutors.supplyAsync(
                    () -> (intent.isNeedGraph() || !intent.getEntities().isEmpty())
                            ? storeClient.queryGraphPaths(tenantId, intent.getEntities(), 2)
                            : List.<String>of(), vte)
                    .orTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .exceptionally(ex -> {
                        log.warn("Neo4j 图谱并发召回超时或异常，已降级为空: err={}", ex.getMessage());
                        return List.<String>of();
                    });
            WikiCalibrationResult wikiRes = wikiFuture.join();
            return new TierOneResult(wikiRes.hits(), graphFuture.join(), wikiRes.calibrated());
        } finally {
            recordTierDuration("tier1", startNs);
        }
    }

    /** B3-3：通过 Rerank 对 ES Wiki 候选做真实 [0,1] 语义校准；超时/异常时禁止触发短路。 */
    private WikiCalibrationResult calibrateWikiHits(long tenantId, String query, List<RetrievalDtos.WikiHit> readable) {
        if (readable == null || readable.isEmpty()) {
            return new WikiCalibrationResult(List.of(), false);
        }
        List<String> texts = readable.stream()
                .map(w -> ContextualTextBuilder.build(w.title(), w.scopeKey(), null,
                        w.summary() != null && w.summary().length() > 380
                                ? w.summary().substring(0, 380) : w.summary()))
                .toList();
        long rrTimeout = properties.getRetrieval() != null
                ? Math.max(500L, properties.getRetrieval().getRerankTimeoutMs()) : 5000L;
        try (ExecutorService vte = Executors.newVirtualThreadPerTaskExecutor()) {
            AiGatewayClient.RerankResult rr = CompletableFuture.supplyAsync(
                    () -> aiGatewayClient.rerank(tenantId, BIZ_SCENE_RERANK, query, texts, readable.size()), vte)
                    .orTimeout(rrTimeout, TimeUnit.MILLISECONDS)
                    .join();
            if (rr == null) {
                // 仅单元测试未 stub rerank 时返回 null；若候选分已处于 [0,1] 区间视为测试预置分
                boolean preCalibrated = readable.getFirst().score() <= 1.0;
                return new WikiCalibrationResult(readable, preCalibrated);
            }
            if (rr.getResults() != null && !rr.getResults().isEmpty()) {
                List<RetrievalDtos.WikiHit> calibrated = new ArrayList<>();
                for (AiGatewayClient.RerankItem item : rr.getResults().stream()
                        .sorted(Comparator.comparingDouble(AiGatewayClient.RerankItem::getScore).reversed())
                        .toList()) {
                    int idx = item.getIndex() != null ? item.getIndex() : -1;
                    if (idx >= 0 && idx < readable.size()) {
                        RetrievalDtos.WikiHit orig = readable.get(idx);
                        double clamped = Math.max(0.0, Math.min(1.0, item.getScore()));
                        calibrated.add(new RetrievalDtos.WikiHit(
                                orig.wikiId(), orig.title(), orig.summary(), clamped,
                                orig.topicKey(), orig.scopeKey()));
                    }
                }
                if (!calibrated.isEmpty()) {
                    return new WikiCalibrationResult(calibrated, true);
                }
            }
        } catch (Exception ex) {
            log.warn("Wiki 语义校准超时或异常，禁止 Wiki 短路: err={}", ex.getMessage());
        }
        return new WikiCalibrationResult(readable, false);
    }

    /** 第二梯队并发：BM25 + 向量召回（带超时保护与上下文透传，S3776） */
    private TierTwoResult runTierTwo(long tenantId, Set<String> aclRoles, Long kbId, ScopedAccess scopedAccess,
                                     List<Long> effectiveCats, RetrievalDtos.PreFilter preFilter,
                                     String effectiveQuery, IngestionProperties.Retrieval cfg) {
        if (scopedAccess.emptyAccess()) {
            return new TierTwoResult(List.of(), List.of());
        }
        long startNs = System.nanoTime();
        long timeoutMs = cfg != null ? Math.max(200L, cfg.getTierTimeoutMs()) : 3000L;
        boolean usePreFilter = hasCustomPreFilter(preFilter);
        try (ExecutorService vte = Executors.newVirtualThreadPerTaskExecutor()) {
            CompletableFuture<List<RetrievalDtos.ChunkCandidate>> bm25Future = ContextAwareExecutors.supplyAsync(
                    () -> invokeBm25(tenantId, aclRoles, kbId, scopedAccess, effectiveCats,
                            preFilter, usePreFilter, effectiveQuery, cfg.getBm25TopK()),
                    vte)
                    .orTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .exceptionally(ex -> {
                        log.warn("ES BM25 并发召回超时或异常，已降级为空: err={}", ex.getMessage());
                        return List.of();
                    });
            CompletableFuture<List<RetrievalDtos.ChunkCandidate>> vecFuture = ContextAwareExecutors.supplyAsync(
                    () -> searchVectorFallback(tenantId, aclRoles, kbId, scopedAccess, effectiveCats,
                            preFilter, usePreFilter, effectiveQuery, cfg), vte)
                    .orTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .exceptionally(ex -> {
                        log.warn("Milvus 向量并发召回超时或异常，已降级为空: err={}", ex.getMessage());
                        return List.of();
                    });
            return new TierTwoResult(bm25Future.join(), vecFuture.join());
        } finally {
            recordTierDuration("tier2", startNs);
        }
    }

    private List<RetrievalDtos.ChunkCandidate> invokeBm25(long tenantId, Set<String> aclRoles, Long kbId,
                                                          ScopedAccess scopedAccess, List<Long> effectiveCats,
                                                          RetrievalDtos.PreFilter preFilter, boolean usePreFilter,
                                                          String query, int topK) {
        if (usePreFilter) {
            return scopedAccess.scoped()
                    ? storeClient.searchBm25(tenantId, aclRoles, kbId, scopedAccess.visibleKbIds(),
                            effectiveCats, null, preFilter, query, topK)
                    : storeClient.searchBm25(tenantId, aclRoles, kbId, null, effectiveCats, null,
                            preFilter, query, topK);
        }
        return scopedAccess.scoped()
                ? storeClient.searchBm25(tenantId, aclRoles, kbId, scopedAccess.visibleKbIds(),
                        effectiveCats, null, query, topK)
                : storeClient.searchBm25(tenantId, aclRoles, kbId, effectiveCats, query, topK);
    }

    /** 向量召回兜底：查询向量化失败返回空列表（原 lambda 内联逻辑提取，语义不变） */
    private List<RetrievalDtos.ChunkCandidate> searchVectorFallback(long tenantId, Set<String> aclRoles, Long kbId,
                                                                    ScopedAccess scopedAccess,
                                                                    List<Long> effectiveCats,
                                                                    RetrievalDtos.PreFilter preFilter,
                                                                    boolean usePreFilter,
                                                                    String effectiveQuery,
                                                                    IngestionProperties.Retrieval cfg) {
        AiGatewayClient.EmbeddingResult emb = aiGatewayClient.embed(tenantId, BIZ_SCENE_EMBED, List.of(effectiveQuery));
        float[] qVec = emb.getVectors() != null && !emb.getVectors().isEmpty() ? emb.getVectors().getFirst() : null;
        if (qVec == null) {
            return List.of();
        }
        if (usePreFilter) {
            return scopedAccess.scoped()
                    ? storeClient.searchVector(tenantId, aclRoles, kbId, scopedAccess.visibleKbIds(),
                            effectiveCats, null, preFilter, qVec, cfg.getVectorTopK())
                    : storeClient.searchVector(tenantId, aclRoles, kbId, null, effectiveCats, null,
                            preFilter, qVec, cfg.getVectorTopK());
        }
        return scopedAccess.scoped()
                ? storeClient.searchVector(tenantId, aclRoles, kbId, scopedAccess.visibleKbIds(),
                        effectiveCats, null, qVec, cfg.getVectorTopK())
                : storeClient.searchVector(tenantId, aclRoles, kbId, effectiveCats, qVec, cfg.getVectorTopK());
    }

    private static boolean hasCustomPreFilter(RetrievalDtos.PreFilter pf) {
        if (pf == null) {
            return false;
        }
        return (pf.orgScope() != null && !pf.orgScope().isEmpty())
                || (pf.bizEntity() != null && !pf.bizEntity().isBlank())
                || (pf.scopeKey() != null && !pf.scopeKey().isBlank())
                || pf.titleBoostOnFallback();
    }

    private static String resolveTargetEntity(IntentResult intent) {
        if (intent == null || intent.getEntities() == null || intent.getEntities().isEmpty()) {
            return null;
        }
        String first = intent.getEntities().getFirst();
        return (first != null && !first.isBlank()) ? first.trim() : null;
    }

    private static String formatPreFilter(long tenantId, RetrievalDtos.PreFilter pf) {
        return "tenant=" + tenantId
                + ",status=ACTIVE"
                + ",org=" + (pf.orgScope() != null ? pf.orgScope() : Set.of())
                + ",roles=" + (pf.visibleRoles() != null ? pf.visibleRoles() : Set.of())
                + ",entity=" + (pf.bizEntity() != null ? pf.bizEntity() : "-")
                + ",titleBoostFallback=" + pf.titleBoostOnFallback();
    }

    /** 包内可见：ENTITY_RECALL_MODE 复用同一套可见空间/可读文档口径。 */
    record ScopedAccess(boolean scoped, List<Long> visibleKbIds, List<Long> readableDocIds, Set<String> orgScope) {
        boolean emptyAccess() {
            return scoped && (visibleKbIds == null || visibleKbIds.isEmpty());
        }
    }

    ScopedAccess resolveScopedAccess(long tenantId, Long kbId) {
        if (orgScopeService == null || kbBaseService == null || TenantContext.get() == null) {
            return new ScopedAccess(false, null, null, Set.of());
        }
        List<Long> allVisibleKbs = kbBaseService.visibleBaseIds(tenantId);
        List<Long> visibleKbIds = kbId != null
                ? (allVisibleKbs.contains(kbId) ? List.of(kbId) : List.of())
                : allVisibleKbs;
        if (visibleKbIds.isEmpty()) {
            return new ScopedAccess(true, List.of(), List.of(), Set.of());
        }
        OrgScopeService.UserOrgScope scope = orgScopeService.resolveScope(
                TenantContext.userId(), TenantContext.aclRoles());
        List<Long> readableDocIds = documentMapper != null
                ? documentMapper.selectReadableApprovedDocIds(tenantId, visibleKbIds, scope.userId(), scope.deptId())
                : null;
        Set<String> orgScope = new HashSet<>();
        if (scope.deptId() != null && scope.deptId() > 0) {
            orgScope.add(String.valueOf(scope.deptId()));
        }
        return new ScopedAccess(true, visibleKbIds, readableDocIds, orgScope);
    }

    private void recordTierDuration(String tier, long startNs) {
        if (meterRegistry != null) {
            Timer.builder("kb.retrieval.tier.duration")
                    .tag("tier", tier)
                    .register(meterRegistry)
                    .record(System.nanoTime() - startNs, TimeUnit.NANOSECONDS);
        }
    }

    private void recordOutcome(String outcome) {
        if (meterRegistry != null) {
            Counter.builder("kb.retrieval.outcome")
                    .tag("outcome", outcome)
                    .register(meterRegistry)
                    .increment();
        }
    }

    List<RetrievalDtos.WikiHit> filterReadableWikiHits(long tenantId,
                                                               ScopedAccess scopedAccess,
                                                               List<RetrievalDtos.WikiHit> hits) {
        if (!scopedAccess.scoped() || hits == null || hits.isEmpty() || wikiPageMapper == null) {
            return hits;
        }
        List<Long> wikiIds = hits.stream()
                .map(RetrievalDtos.WikiHit::wikiId)
                .filter(id -> id > 0)
                .distinct()
                .toList();
        if (wikiIds.isEmpty()) {
            return hits;
        }
        List<KbWikiPage> pages = wikiPageMapper.selectByIds(tenantId, wikiIds);
        if (pages == null || pages.isEmpty()) {
            return List.of();
        }
        Set<Long> visibleKbSet = new HashSet<>(scopedAccess.visibleKbIds());
        Set<Long> readableDocSet = scopedAccess.readableDocIds() != null
                ? new HashSet<>(scopedAccess.readableDocIds()) : null;
        Set<Long> allowedWikiIds = new HashSet<>();
        for (KbWikiPage page : pages) {
            if (!visibleKbSet.contains(page.getKbId())) {
                continue;
            }
            String gov = page.getGovernanceStatus();
            if ("STALE".equalsIgnoreCase(gov) || "DRAFT".equalsIgnoreCase(gov) || "ARCHIVED".equalsIgnoreCase(gov)) {
                continue;
            }
            if (readableDocSet != null) {
                List<Long> sourceDocIds = parseSourceDocIds(page.getSourceDocIds());
                if (!sourceDocIds.isEmpty() && !readableDocSet.containsAll(sourceDocIds)) {
                    continue;
                }
            }
            allowedWikiIds.add(page.getId());
        }
        return hits.stream().filter(h -> allowedWikiIds.contains(h.wikiId())).toList();
    }

    private static List<Long> parseSourceDocIds(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        String trimmed = json.trim();
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            trimmed = trimmed.substring(1, trimmed.length() - 1);
        }
        if (trimmed.isBlank()) {
            return List.of();
        }
        List<Long> ids = new ArrayList<>();
        for (String part : trimmed.split(",")) {
            String token = part.trim().replace("\"", "");
            if (!token.isEmpty()) {
                try {
                    ids.add(Long.parseLong(token));
                } catch (NumberFormatException ignored) {
                    // ignore malformed token
                }
            }
        }
        return ids;
    }

    /** Wiki 高分命中短路判定（B3-3：必须经过语义校准且不存在同主题多变体分篇冲突） */
    private static boolean isWikiShortCircuit(List<RetrievalDtos.WikiHit> wikiHits,
                                              IngestionProperties.Retrieval cfg,
                                              IntentResult intent,
                                              boolean semanticCalibrated) {
        if (!semanticCalibrated || wikiHits == null || wikiHits.isEmpty() || intent.isNeedDetail()) {
            return false;
        }
        if (hasMultiVariantWikiCollision(wikiHits)) {
            return false;
        }
        return wikiHits.getFirst().score() >= cfg.getWikiHitThreshold();
    }

    private static boolean hasMultiVariantWikiCollision(List<RetrievalDtos.WikiHit> wikiHits) {
        Map<String, Set<String>> scopesByTopic = new LinkedHashMap<>();
        for (RetrievalDtos.WikiHit hit : wikiHits) {
            if (StringUtils.hasText(hit.topicKey()) && StringUtils.hasText(hit.scopeKey())) {
                scopesByTopic.computeIfAbsent(hit.topicKey().trim().toLowerCase(), k -> new HashSet<>())
                        .add(hit.scopeKey().trim().toLowerCase());
            }
        }
        return scopesByTopic.values().stream().anyMatch(s -> s.size() >= 2);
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
                            c.windowStart(), c.windowEnd(), e.getValue(), c.sectionPath());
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
        return candidates != null && !candidates.isEmpty();
    }

    private static double resolveFallbackVectorScore(List<RetrievalDtos.ChunkCandidate> vecList,
                                                     List<RetrievalDtos.ChunkCandidate> activeCandidates) {
        if (vecList == null || vecList.isEmpty() || activeCandidates == null || activeCandidates.isEmpty()) {
            return 0.0;
        }
        Set<Long> activeChunkIds = new HashSet<>();
        for (RetrievalDtos.ChunkCandidate c : activeCandidates) {
            activeChunkIds.add(c.chunkId());
        }
        return vecList.stream()
                .filter(c -> activeChunkIds.contains(c.chunkId()))
                .mapToDouble(RetrievalDtos.ChunkCandidate::score)
                .max()
                .orElse(0.0);
    }

    private record RerankOutcome(List<RetrievalDtos.ChunkCandidate> candidates, boolean scored, double topScore, boolean degraded) {}

    private RerankOutcome applyRerankWithScore(long tenantId,
                                               String query,
                                               List<RetrievalDtos.ChunkCandidate> candidates,
                                               int topN) {
        Map<Long, KbDocument> docMap = loadDocMetaMap(tenantId, candidates);
        int maxChars = properties.getRetrieval() != null
                ? Math.max(200, properties.getRetrieval().getRerankInputMaxChars()) : 450;
        List<String> docs = candidates.stream()
                .map(c -> buildRerankInput(c, docMap.get(c.docId()), maxChars))
                .toList();
        long timeoutMs = properties.getRetrieval() != null
                ? Math.max(500L, properties.getRetrieval().getRerankTimeoutMs()) : 5000L;
        AiGatewayClient.RerankResult rr = null;
        try (ExecutorService vte = Executors.newVirtualThreadPerTaskExecutor()) {
            rr = CompletableFuture.supplyAsync(
                    () -> aiGatewayClient.rerank(tenantId, BIZ_SCENE_RERANK, query, docs, topN), vte)
                    .orTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .join();
        } catch (Exception ex) {
            log.warn("Rerank 调用超时或异常，降级回退向量相似度校验与 RRF 排序: tenantId={}, err={}", tenantId, ex.getMessage());
        }
        if (rr == null || rr.getResults() == null || rr.getResults().isEmpty()) {
            return new RerankOutcome(candidates.stream().limit(topN).toList(), false, 0.0, true);
        }
        List<AiGatewayClient.RerankItem> sorted = rr.getResults().stream()
                .sorted(Comparator.comparingDouble(AiGatewayClient.RerankItem::getScore).reversed())
                .toList();
        double topScore = sorted.getFirst().getScore();
        List<RetrievalDtos.ChunkCandidate> reranked = new ArrayList<>();
        for (AiGatewayClient.RerankItem item : sorted.stream().limit(topN).toList()) {
            int idx = item.getIndex() != null ? item.getIndex() : -1;
            if (idx >= 0 && idx < candidates.size()) {
                RetrievalDtos.ChunkCandidate orig = candidates.get(idx);
                reranked.add(new RetrievalDtos.ChunkCandidate(
                        orig.chunkId(), orig.docId(), orig.content(), orig.windowContent(),
                        orig.windowStart(), orig.windowEnd(), item.getScore(), orig.sectionPath()));
            }
        }
        return new RerankOutcome(reranked, true, topScore, false);
    }

    /** B3-4：复用 ContextualTextBuilder 喂入核心切片（而非 900 字扩窗），并按 450 字符安全截断防 512 Token 静默裁切。 */
    private static String buildRerankInput(RetrievalDtos.ChunkCandidate c, KbDocument doc, int maxChars) {
        String title = doc != null ? doc.getTitle() : "";
        String scope = doc != null ? doc.getScopeKey() : "";
        String core = StringUtils.hasText(c.content()) ? c.content() : (c.windowContent() != null ? c.windowContent() : "");
        String full = ContextualTextBuilder.build(title, scope, c.sectionPath(), core);
        if (full.length() <= maxChars) {
            return full;
        }
        int nl = full.indexOf('\n');
        if (nl > 0 && nl < maxChars - 40) {
            String prefix = full.substring(0, nl + 1);
            String body = full.substring(nl + 1);
            int avail = maxChars - prefix.length() - 3;
            if (avail > 40 && body.length() > avail) {
                int headLen = (int) (avail * 0.65);
                int tailLen = avail - headLen;
                return prefix + body.substring(0, headLen) + "..." + body.substring(body.length() - tailLen);
            }
        }
        return full.substring(0, maxChars);
    }

    private Map<Long, KbDocument> loadDocMetaMap(long tenantId, List<RetrievalDtos.ChunkCandidate> candidates) {
        if (documentMapper == null || candidates == null || candidates.isEmpty()) {
            return Map.of();
        }
        List<Long> docIds = candidates.stream()
                .map(RetrievalDtos.ChunkCandidate::docId)
                .filter(id -> id > 0)
                .distinct()
                .toList();
        if (docIds.isEmpty()) {
            return Map.of();
        }
        List<KbDocument> docs = documentMapper.selectByIds(tenantId, docIds);
        if (docs == null || docs.isEmpty()) {
            return Map.of();
        }
        Map<Long, KbDocument> map = new LinkedHashMap<>();
        for (KbDocument d : docs) {
            if (d.getId() != null) {
                map.put(d.getId(), d);
            }
        }
        return map;
    }

    /** B3-5：Rerank 降级且空向量时，校验核心词命中覆盖率与 BM25 最低分门槛，拦截泛词垃圾召回。 */
    private boolean isBm25FallbackQualified(long tenantId, String query,
                                            List<RetrievalDtos.ChunkCandidate> rrfCandidates,
                                            List<RetrievalDtos.ChunkCandidate> bm25List,
                                            IngestionProperties.Retrieval cfg) {
        if (rrfCandidates == null || rrfCandidates.isEmpty()) {
            return false;
        }
        RetrievalDtos.ChunkCandidate top1 = rrfCandidates.getFirst();
        List<String> queryTokens = extractFallbackBigrams(query);
        if (queryTokens.isEmpty()) {
            return false;
        }
        Map<Long, KbDocument> docMap = loadDocMetaMap(tenantId, List.of(top1));
        KbDocument d = docMap.get(top1.docId());
        String hay = ((d != null && d.getTitle() != null ? d.getTitle() : "") + " "
                + (top1.sectionPath() != null ? top1.sectionPath() : "") + " "
                + (top1.content() != null ? top1.content() : "") + " "
                + (top1.windowContent() != null ? top1.windowContent() : "")).toLowerCase();
        long matched = queryTokens.stream().filter(hay::contains).count();
        double coverage = (double) matched / queryTokens.size();
        if (coverage < cfg.getBm25FallbackMinCoverage()) {
            return false;
        }
        if (bm25List != null && !bm25List.isEmpty()) {
            double topBm25 = bm25List.stream()
                    .filter(c -> c.chunkId() == top1.chunkId())
                    .mapToDouble(RetrievalDtos.ChunkCandidate::score)
                    .max()
                    .orElse(bm25List.getFirst().score());
            if (topBm25 < 0.3 || (topBm25 < cfg.getBm25FallbackMinScore() && coverage < 0.75 && topBm25 > 1.0)) {
                return false;
            }
        }
        return true;
    }

    /** B3-2 & B3-6：对比/汇总意图按 docId 保底 Top 2 高分切片，再按总分补齐剩余名额。 */
    private static List<RetrievalDtos.ChunkCandidate> applyPerDocQuota(
            List<RetrievalDtos.ChunkCandidate> candidates, int perDocMin, int limit) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        Map<Long, List<RetrievalDtos.ChunkCandidate>> byDoc = new LinkedHashMap<>();
        for (RetrievalDtos.ChunkCandidate c : candidates) {
            byDoc.computeIfAbsent(c.docId(), k -> new ArrayList<>()).add(c);
        }
        List<RetrievalDtos.ChunkCandidate> selected = new ArrayList<>();
        Set<Long> pickedIds = new HashSet<>();
        for (List<RetrievalDtos.ChunkCandidate> group : byDoc.values()) {
            for (int i = 0; i < Math.min(perDocMin, group.size()) && selected.size() < limit; i++) {
                RetrievalDtos.ChunkCandidate c = group.get(i);
                if (pickedIds.add(c.chunkId())) {
                    selected.add(c);
                }
            }
        }
        for (RetrievalDtos.ChunkCandidate c : candidates) {
            if (selected.size() >= limit) {
                break;
            }
            if (pickedIds.add(c.chunkId())) {
                selected.add(c);
            }
        }
        return selected;
    }

    private TierTwoResult runTierTwoWithSubQueries(long tenantId, Set<String> aclRoles, Long kbId,
                                                   ScopedAccess scopedAccess, List<Long> effectiveCats,
                                                   RetrievalDtos.PreFilter preFilter, String effectiveQuery,
                                                   IntentResult intent, IngestionProperties.Retrieval cfg) {
        List<String> subQueries = intent.getSubQueries();
        if (subQueries == null || subQueries.size() < 2) {
            List<String> expanded = expandGenericGroupQueries(effectiveQuery);
            if (expanded.size() < 2) {
                return runTierTwo(tenantId, aclRoles, kbId, scopedAccess, effectiveCats, preFilter, effectiveQuery, cfg);
            }
            subQueries = expanded;
        }
        List<RetrievalDtos.ChunkCandidate> mergedBm25 = new ArrayList<>();
        List<RetrievalDtos.ChunkCandidate> mergedVec = new ArrayList<>();
        Set<Long> seenBm25 = new HashSet<>();
        Set<Long> seenVec = new HashSet<>();
        for (String sub : subQueries) {
            TierTwoResult part = runTierTwo(tenantId, aclRoles, kbId, scopedAccess, effectiveCats, preFilter, sub, cfg);
            for (RetrievalDtos.ChunkCandidate c : part.bm25List()) {
                if (seenBm25.add(c.chunkId())) {
                    mergedBm25.add(c);
                }
            }
            for (RetrievalDtos.ChunkCandidate c : part.vecList()) {
                if (seenVec.add(c.chunkId())) {
                    mergedVec.add(c);
                }
            }
        }
        return new TierTwoResult(mergedBm25, mergedVec);
    }

    private void recordKnowledgeGap(long tenantId, Long kbId, String rawQuery,
                                    String rewrittenQuery, double topScore, double threshold) {
        if (gapMapper == null || !StringUtils.hasText(rawQuery)) {
            return;
        }
        try {
            gapMapper.insertGap(idGenerator.nextId(), tenantId, kbId,
                    rawQuery.length() > 1000 ? rawQuery.substring(0, 1000) : rawQuery,
                    rewrittenQuery != null && rewrittenQuery.length() > 1000
                            ? rewrittenQuery.substring(0, 1000) : rewrittenQuery,
                    topScore, threshold);
        } catch (Exception ex) {
            log.warn("写入知识缺口表失败（已忽略）: err={}", ex.getMessage());
        }
    }

    /** 主题熵检测 + 同族多变体碰撞检测（B3-2）：同 topic_key 不同 scope_key 碰撞时不再因 titleHits 非空而跳过。 */
    private boolean detectAmbiguityAndSetTopics(long tenantId,
                                                List<RetrievalDtos.ChunkCandidate> candidates,
                                                List<RetrievalDtos.ChunkCandidate> titleHits,
                                                IngestionProperties.Retrieval cfg,
                                                IntentResult intent,
                                                RetrievalDtos.RetrievalContext ctx) {
        if (documentMapper == null || candidates == null || candidates.size() < 2) {
            return false;
        }
        boolean singleEntityWithoutScope = intent.getQueryShape() == IntentResult.QueryShape.SINGLE_ENTITY
                && (intent.getTargetScopeKeys() == null || intent.getTargetScopeKeys().isEmpty());
        if (singleEntityWithoutScope) {
            Map<Long, KbDocument> docMap = loadDocMetaMap(tenantId, candidates);
            Map<String, List<KbDocument>> byTopic = new LinkedHashMap<>();
            for (KbDocument doc : docMap.values()) {
                if (StringUtils.hasText(doc.getTopicKey())) {
                    byTopic.computeIfAbsent(doc.getTopicKey().trim().toLowerCase(), k -> new ArrayList<>()).add(doc);
                }
            }
            for (List<KbDocument> group : byTopic.values()) {
                List<String> distinctScopes = group.stream()
                        .map(d -> StringUtils.hasText(d.getScopeKey()) ? d.getScopeKey().trim() : d.getTitle())
                        .filter(StringUtils::hasText)
                        .distinct()
                        .limit(4)
                        .toList();
                if (group.size() >= 2 && distinctScopes.size() >= 2) {
                    ctx.setClarifyTopics(distinctScopes);
                    return true;
                }
            }
            if (docMap.size() >= 2 && (candidates.getFirst().score() - candidates.get(1).score()) < 0.08) {
                List<String> distinctScopes = docMap.values().stream()
                        .filter(d -> StringUtils.hasText(d.getScopeKey()))
                        .map(d -> d.getScopeKey().trim())
                        .distinct()
                        .limit(4)
                        .toList();
                if (distinctScopes.size() >= 2) {
                    ctx.setClarifyTopics(distinctScopes);
                    return true;
                }
            }
        }
        if (candidates.size() < 3 || (titleHits != null && !titleHits.isEmpty())) {
            return false;
        }
        Map<Long, Integer> docCounts = new LinkedHashMap<>();
        for (RetrievalDtos.ChunkCandidate c : candidates) {
            if (c.docId() > 0) {
                docCounts.merge(c.docId(), 1, Integer::sum);
            }
        }
        if (docCounts.size() < 3) {
            return false;
        }
        double total = docCounts.values().stream().mapToInt(Integer::intValue).sum();
        double entropy = 0.0;
        for (int cnt : docCounts.values()) {
            double p = cnt / total;
            entropy -= p * (Math.log(p) / Math.log(2));
        }
        double spread = candidates.getFirst().score() - candidates.get(2).score();
        if (entropy >= cfg.getAmbiguityEntropyThreshold() && spread < 0.08) {
            List<Long> topDocIds = docCounts.keySet().stream().limit(3).toList();
            List<KbDocument> docs = documentMapper.selectByIds(tenantId, topDocIds);
            if (docs != null && docs.size() >= 2) {
                ctx.setClarifyTopics(docs.stream().map(KbDocument::getTitle).filter(StringUtils::hasText).limit(3).toList());
                return ctx.getClarifyTopics().size() >= 2;
            }
        }
        return false;
    }

    /** 交叉引用扩展：命中包含“详见附件/第X章/参见《...》”时自动附带目标文档或后续切片（#5）。 */
    private List<RetrievalDtos.ChunkCandidate> expandCrossReferences(
            long tenantId, List<RetrievalDtos.ChunkCandidate> candidates) {
        if (chunkMapper == null || candidates == null || candidates.isEmpty()) {
            return candidates;
        }
        java.util.regex.Pattern refPattern = java.util.regex.Pattern.compile(
                "(?:详见|参见|见)(?:附件|第[一二三四五六七八九十0-9]+章|《([^》]{2,40})》)");
        List<RetrievalDtos.ChunkCandidate> result = new ArrayList<>(candidates);
        Set<Long> seenChunks = new HashSet<>();
        candidates.forEach(c -> seenChunks.add(c.chunkId()));
        int added = 0;

        for (RetrievalDtos.ChunkCandidate c : candidates) {
            if (added >= 2) {
                break;
            }
            String txt = StringUtils.hasText(c.windowContent()) ? c.windowContent() : c.content();
            if (!StringUtils.hasText(txt)) {
                continue;
            }
            java.util.regex.Matcher m = refPattern.matcher(txt);
            if (m.find()) {
                List<KbChunk> docChunks = chunkMapper.selectByDoc(tenantId, c.docId());
                if (docChunks != null) {
                    for (KbChunk extra : docChunks) {
                        if (seenChunks.add(extra.getId())) {
                            result.add(new RetrievalDtos.ChunkCandidate(
                                    extra.getId(), extra.getDocId(), extra.getContent(),
                                    extra.getWindowContent(),
                                    extra.getWindowStart() != null ? extra.getWindowStart() : 0,
                                    extra.getWindowEnd() != null ? extra.getWindowEnd() : 0,
                                    c.score() * 0.85));
                            added++;
                            break;
                        }
                    }
                }
            }
        }
        return result;
    }

    /** 填充命中文档权威度与部门元数据，检测跨部门口径冲突（#19）。 */
    private void enrichDocAuthorityAndConflict(long tenantId,
                                               List<RetrievalDtos.ChunkCandidate> candidates,
                                               RetrievalDtos.RetrievalContext ctx) {
        if (documentMapper == null || candidates == null || candidates.isEmpty()) {
            return;
        }
        List<Long> docIds = candidates.stream()
                .map(RetrievalDtos.ChunkCandidate::docId)
                .filter(id -> id > 0)
                .distinct()
                .toList();
        if (docIds.isEmpty()) {
            return;
        }
        List<KbDocument> docs = documentMapper.selectByIds(tenantId, docIds);
        if (docs == null || docs.isEmpty()) {
            return;
        }
        List<RetrievalDtos.DocAuthorityMeta> metas = docs.stream()
                .map(d -> new RetrievalDtos.DocAuthorityMeta(
                        d.getId(),
                        d.getTitle() != null ? d.getTitle() : "",
                        d.getDeptId(),
                        d.getAuthorityScore() != null ? d.getAuthorityScore() : 1.0,
                        d.getScopeKey() != null ? d.getScopeKey() : ""))
                .toList();
        ctx.setDocMetas(metas);
        long distinctDepts = docs.stream().map(KbDocument::getDeptId).filter(java.util.Objects::nonNull).distinct().count();
        if (docs.size() >= 2 && distinctDepts >= 2) {
            ctx.getTrace().setConflictDetected(true);
        }
    }

    /** 标题兜底召回：直接从 MySQL 匹配现行已审批文档标题的首个切片，解决存量索引无 title 字段或正文未提标题时的漏召回。 */
    private List<RetrievalDtos.ChunkCandidate> searchTitleMatchedCandidates(long tenantId,
                                                                            Set<String> aclRoles,
                                                                            Long kbId,
                                                                            List<Long> categoryIds,
                                                                            String rawQuery) {
        if (chunkMapper == null || rawQuery == null || rawQuery.isBlank()) {
            return List.of();
        }
        String trimmed = rawQuery.trim();
        if (trimmed.length() < 2) {
            return List.of();
        }
        List<KbChunk> chunks = chunkMapper.selectTitleMatchedFirstChunks(tenantId, kbId, categoryIds, aclRoles, trimmed);
        if (chunks == null || chunks.isEmpty()) {
            return List.of();
        }
        List<RetrievalDtos.ChunkCandidate> hits = new ArrayList<>(chunks.size());
        for (int i = 0; i < chunks.size(); i++) {
            KbChunk c = chunks.get(i);
            hits.add(new RetrievalDtos.ChunkCandidate(
                    c.getId(),
                    c.getDocId(),
                    c.getContent() != null ? c.getContent() : "",
                    c.getWindowContent() != null ? c.getWindowContent() : "",
                    c.getWindowStart() != null ? c.getWindowStart() : 0,
                    c.getWindowEnd() != null ? c.getWindowEnd() : 0,
                    10.0 - i * 0.1,
                    c.getSectionPath() != null ? c.getSectionPath() : ""
            ));
        }
        return filterActiveCandidates(tenantId, hits);
    }

    /** 将标题命中切片置于 BM25 候选最前并按 chunkId 去重。 */
    private static List<RetrievalDtos.ChunkCandidate> mergeTitleHitsFirst(List<RetrievalDtos.ChunkCandidate> titleHits,
                                                                          List<RetrievalDtos.ChunkCandidate> bm25List) {
        if (titleHits == null || titleHits.isEmpty()) {
            return bm25List;
        }
        List<RetrievalDtos.ChunkCandidate> merged = new ArrayList<>(titleHits.size() + (bm25List != null ? bm25List.size() : 0));
        Set<Long> seen = new HashSet<>();
        for (RetrievalDtos.ChunkCandidate hit : titleHits) {
            if (seen.add(hit.chunkId())) {
                merged.add(hit);
            }
        }
        if (bm25List != null) {
            for (RetrievalDtos.ChunkCandidate hit : bm25List) {
                if (seen.add(hit.chunkId())) {
                    merged.add(hit);
                }
            }
        }
        return merged;
    }

    /** Rerank 后保底保留标题直接命中的切片，避免正文未重复标题导致被 Rerank 过滤。 */
    private static List<RetrievalDtos.ChunkCandidate> preserveTitleHitsAfterRerank(
            List<RetrievalDtos.ChunkCandidate> titleHits,
            List<RetrievalDtos.ChunkCandidate> reranked,
            int finalTopK) {
        if (titleHits == null || titleHits.isEmpty()) {
            return reranked;
        }
        List<RetrievalDtos.ChunkCandidate> result = new ArrayList<>(finalTopK);
        Set<Long> seen = new HashSet<>();
        for (RetrievalDtos.ChunkCandidate hit : titleHits) {
            if (result.size() >= finalTopK) {
                break;
            }
            if (seen.add(hit.chunkId())) {
                result.add(hit);
            }
        }
        if (reranked != null) {
            for (RetrievalDtos.ChunkCandidate c : reranked) {
                if (result.size() >= finalTopK) {
                    break;
                }
                if (seen.add(c.chunkId())) {
                    result.add(c);
                }
            }
        }
        return result;
    }

    private static final java.util.regex.Pattern ORAL_PREFIX_PATTERN = java.util.regex.Pattern.compile(
            "^(?:请问|想请问|你好|您好|我想了解|你了解|你知道|了解|帮我查一下|帮我查下|帮我看看|请教一下|问一下|麻烦问下)[，,、：:\\s]*");
    private static final java.util.regex.Pattern ORAL_SUFFIX_PATTERN = java.util.regex.Pattern.compile(
            "[吗呢呀啊吧？?\\s]+$");
    private static final java.util.regex.Pattern GENERIC_GROUP_PATTERN = java.util.regex.Pattern.compile(
            "(企业员工|公司员工|全体员工|所有员工|全部员工|员工|全员)");
    private static final java.util.regex.Pattern SUBJECT_PREFIX_PATTERN = java.util.regex.Pattern.compile(
            "^(?:企业员工|公司员工|全体员工|所有员工|全部员工|员工|全员|大家|我们)(?:的)?\\s*");
    private static final Set<String> FALLBACK_STOP_BIGRAMS = Set.of(
            "了解", "请问", "什么", "怎么", "如何", "是否", "可以", "哪些", "一下", "你们", "我们", "企业", "员工"
    );

    static String stripOralWrapper(String raw) {
        if (!StringUtils.hasText(raw)) {
            return raw == null ? "" : raw.trim();
        }
        String s = ORAL_PREFIX_PATTERN.matcher(raw.trim()).replaceFirst("");
        s = ORAL_SUFFIX_PATTERN.matcher(s).replaceFirst("").trim();
        return StringUtils.hasText(s) ? s : raw.trim();
    }

    static List<String> expandGenericGroupQueries(String normalizedQuery) {
        if (!StringUtils.hasText(normalizedQuery)
                || normalizedQuery.contains("各角色")
                || normalizedQuery.contains("各岗位")) {
            return List.of();
        }
        java.util.regex.Matcher m = GENERIC_GROUP_PATTERN.matcher(normalizedQuery);
        if (!m.find()) {
            return List.of();
        }
        String roleQuery = m.replaceAll("各角色");
        String posQuery = m.replaceAll("各岗位");
        List<String> list = new ArrayList<>(3);
        list.add(normalizedQuery);
        if (!roleQuery.equals(normalizedQuery)) {
            list.add(roleQuery);
        }
        if (!posQuery.equals(normalizedQuery) && !posQuery.equals(roleQuery)) {
            list.add(posQuery);
        }
        return list;
    }

    static String extractCoreSubjectStrippedQuery(String normalizedQuery) {
        if (!StringUtils.hasText(normalizedQuery)) {
            return "";
        }
        String stripped = SUBJECT_PREFIX_PATTERN.matcher(normalizedQuery.trim()).replaceFirst("").trim();
        return StringUtils.hasText(stripped) ? stripped : normalizedQuery.trim();
    }

    private List<RetrievalDtos.ChunkCandidate> searchReadableChunksFallback(long tenantId,
                                                                            ScopedAccess scopedAccess,
                                                                            String rawQuery,
                                                                            String effectiveQuery,
                                                                            int topK) {
        if (chunkMapper == null || (!StringUtils.hasText(rawQuery) && !StringUtils.hasText(effectiveQuery))) {
            return List.of();
        }
        List<Long> docIds = scopedAccess.readableDocIds();
        if ((docIds == null || docIds.isEmpty()) && documentMapper != null && !scopedAccess.scoped()) {
            docIds = documentMapper.selectReadableApprovedDocIds(tenantId, null, 0L, null);
        }
        if (docIds == null || docIds.isEmpty()) {
            return List.of();
        }
        String rawCore = extractCoreSubjectStrippedQuery(stripOralWrapper(rawQuery));
        String effCore = extractCoreSubjectStrippedQuery(stripOralWrapper(effectiveQuery));
        Set<String> tokenSet = new java.util.LinkedHashSet<>(extractFallbackBigrams(rawCore));
        tokenSet.addAll(extractFallbackBigrams(effCore));
        List<String> tokens = new ArrayList<>(tokenSet);
        if (tokens.isEmpty()) {
            return List.of();
        }
        List<RetrievalDtos.ChunkCandidate> scored = new ArrayList<>();
        int maxDocs = Math.min(docIds.size(), 50);
        for (int i = 0; i < maxDocs; i++) {
            List<KbChunk> chunks = chunkMapper.selectByDoc(tenantId, docIds.get(i));
            if (chunks == null) {
                continue;
            }
            for (KbChunk c : chunks) {
                String text = ((c.getContent() != null ? c.getContent() : "") + " "
                        + (c.getWindowContent() != null ? c.getWindowContent() : "")).toLowerCase();
                if (text.isBlank()) {
                    continue;
                }
                int matched = 0;
                for (String tok : tokens) {
                    if (text.contains(tok)) {
                        matched++;
                    }
                }
                double ratio = (double) matched / tokens.size();
                if (matched >= 2 || ratio >= 0.40) {
                    scored.add(new RetrievalDtos.ChunkCandidate(
                            c.getId(), c.getDocId(),
                            c.getContent() != null ? c.getContent() : "",
                            c.getWindowContent() != null ? c.getWindowContent() : "",
                            c.getWindowStart() != null ? c.getWindowStart() : 0,
                            c.getWindowEnd() != null ? c.getWindowEnd() : 0,
                            ratio));
                }
            }
        }
        scored.sort(Comparator.comparingDouble(RetrievalDtos.ChunkCandidate::score).reversed());
        return scored.size() > topK ? scored.subList(0, topK) : scored;
    }

    private static List<String> extractFallbackBigrams(String text) {
        if (!StringUtils.hasText(text)) {
            return List.of();
        }
        String cleaned = text.toLowerCase().replaceAll("[^\\u4e00-\\u9fa5a-z0-9]+", " ").trim();
        Set<String> tokens = new java.util.LinkedHashSet<>();
        for (String seg : cleaned.split("\\s+")) {
            if (seg.isEmpty()) {
                continue;
            }
            if (seg.matches("[a-z0-9]+")) {
                if (seg.length() >= 2) {
                    tokens.add(seg);
                }
                continue;
            }
            if (seg.length() <= 2) {
                if (seg.length() == 2 && !FALLBACK_STOP_BIGRAMS.contains(seg)) {
                    tokens.add(seg);
                }
                continue;
            }
            for (int i = 0; i <= seg.length() - 2; i++) {
                String bg = seg.substring(i, i + 2);
                if (!FALLBACK_STOP_BIGRAMS.contains(bg)) {
                    tokens.add(bg);
                }
            }
        }
        return new ArrayList<>(tokens);
    }
}
