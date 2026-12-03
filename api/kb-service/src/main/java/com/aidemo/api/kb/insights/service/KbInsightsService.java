package com.aidemo.api.kb.insights.service;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbCategory;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.entity.KbWikiPage;
import com.aidemo.api.kb.base.mapper.KbCategoryMapper;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.mapper.KbWikiPageMapper;
import com.aidemo.api.kb.base.service.KbBaseService;
import com.aidemo.api.kb.common.approval.ApprovalStatus;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.insights.vo.CategoryDistributionVO;
import com.aidemo.api.kb.insights.vo.ContentDistributionVO;
import com.aidemo.api.kb.insights.vo.InsightsOverviewVO;
import com.aidemo.api.kb.insights.vo.KeywordDistributionVO;
import com.aidemo.api.kb.insights.vo.TopicGraphVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 知识全景洞察服务：所有聚合均强制按租户 + 可见空间过滤，ES 不可用时优雅降级为 DB 分词聚合。
 */
@Slf4j
@Service
public class KbInsightsService {

    public static final int MAX_TOPIC_GRAPH_NODES = 80;
    private static final int STALE_DAYS = 30;
    private static final Pattern TOKEN_PATTERN = Pattern.compile("[\\p{IsHan}]{2,6}|[A-Za-z][A-Za-z0-9_-]{1,24}");
    private static final Set<String> STOP_WORDS = Set.of(
            "文档", "测试", "关于", "以及", "进行", "使用", "说明", "指南", "规范", "管理",
            "系统", "平台", "企业", "知识", "知识库", "the", "and", "for", "with", "md", "pdf", "docx"
    );

    private final KbBaseService kbBaseService;
    private final KbCategoryMapper categoryMapper;
    private final KbDocumentMapper documentMapper;
    private final KbChunkMapper chunkMapper;
    private final KbWikiPageMapper wikiPageMapper;
    private final IngestionProperties ingestionProperties;
    private final ObjectProvider<ElasticsearchClient> esClientProvider;

    public KbInsightsService(KbBaseService kbBaseService,
                             KbCategoryMapper categoryMapper,
                             KbDocumentMapper documentMapper,
                             KbChunkMapper chunkMapper,
                             KbWikiPageMapper wikiPageMapper,
                             IngestionProperties ingestionProperties,
                             ObjectProvider<ElasticsearchClient> esClientProvider) {
        this.kbBaseService = kbBaseService;
        this.categoryMapper = categoryMapper;
        this.documentMapper = documentMapper;
        this.chunkMapper = chunkMapper;
        this.wikiPageMapper = wikiPageMapper;
        this.ingestionProperties = ingestionProperties;
        this.esClientProvider = esClientProvider;
    }

    public InsightsOverviewVO overview(Long kbId, Integer days) {
        long tenantId = TenantContext.tenantId();
        List<KbBase> bases = resolveAuthorizedBases(tenantId, kbId);
        if (bases.isEmpty()) {
            return new InsightsOverviewVO(0, 0, 0, 0, 0, 0, 0, 0, List.of());
        }
        List<Long> kbIds = bases.stream().map(KbBase::getId).toList();
        LocalDateTime startTime = resolveStartTime(days);

        List<KbDocument> docs = documentMapper.selectInsightDocs(tenantId, kbIds, startTime);
        List<KbWikiPage> wikis = wikiPageMapper.selectInsightWikis(tenantId, kbIds, startTime);
        List<KbCategory> categories = categoryMapper.selectByKbIds(tenantId, kbIds);
        long totalChunks = chunkMapper.countByKbIds(tenantId, kbIds, startTime);

        long publishedWikis = wikis.stream()
                .filter(w -> ApprovalStatus.APPROVED.name().equalsIgnoreCase(w.getApprovalStatus()))
                .count();

        Set<Long> coveredCatIds = new HashSet<>();
        LocalDateTime now = LocalDateTime.now(ZoneId.systemDefault());
        LocalDateTime d7 = now.minusDays(7);
        LocalDateTime d30 = now.minusDays(30);
        long recent7d = 0;
        long recent30d = 0;

        for (KbDocument doc : docs) {
            if (doc.getCategoryId() != null) {
                coveredCatIds.add(doc.getCategoryId());
            }
            if (doc.getCreatedAt() != null) {
                if (!doc.getCreatedAt().isBefore(d7)) {
                    recent7d++;
                }
                if (!doc.getCreatedAt().isBefore(d30)) {
                    recent30d++;
                }
            }
        }

        List<InsightsOverviewVO.DailyTrend> trends = buildDailyTrends(docs, wikis, days == null ? 30 : Math.min(days, 30));
        return new InsightsOverviewVO(
                docs.size(),
                publishedWikis,
                wikis.size(),
                coveredCatIds.size(),
                categories.size(),
                totalChunks,
                recent7d,
                recent30d,
                trends
        );
    }

    public CategoryDistributionVO categoryDistribution(Long kbId, Integer days) {
        long tenantId = TenantContext.tenantId();
        List<KbBase> bases = resolveAuthorizedBases(tenantId, kbId);
        if (bases.isEmpty()) {
            return new CategoryDistributionVO(List.of());
        }
        List<Long> kbIds = bases.stream().map(KbBase::getId).toList();
        LocalDateTime startTime = resolveStartTime(days);

        List<KbDocument> docs = documentMapper.selectInsightDocs(tenantId, kbIds, startTime);
        List<KbCategory> categories = categoryMapper.selectByKbIds(tenantId, kbIds);

        Map<Long, List<KbDocument>> docsByKb = new HashMap<>();
        Map<Long, Long> directDocCount = new HashMap<>();
        Map<Long, LocalDateTime> directLastUpdated = new HashMap<>();
        indexDocsByCategory(docs, docsByKb, directDocCount, directLastUpdated);

        Map<Long, List<KbCategory>> catsByKb = new HashMap<>();
        for (KbCategory cat : categories) {
            catsByKb.computeIfAbsent(cat.getKbId(), k -> new ArrayList<>()).add(cat);
        }

        LocalDateTime staleThreshold = LocalDateTime.now(ZoneId.systemDefault()).minusDays(STALE_DAYS);
        List<CategoryDistributionVO.SpaceCategoryItem> items = new ArrayList<>();
        for (KbBase base : bases) {
            List<KbDocument> kbDocs = docsByKb.getOrDefault(base.getId(), List.of());
            List<KbCategory> kbCats = catsByKb.getOrDefault(base.getId(), List.of());
            List<CategoryDistributionVO.CategoryNode> tree = buildCategoryTree(
                    kbCats, kbDocs.size(), directDocCount, directLastUpdated, staleThreshold);
            items.add(new CategoryDistributionVO.SpaceCategoryItem(
                    base.getId(), base.getName(), kbDocs.size(), tree));
        }
        return new CategoryDistributionVO(items);
    }

    private void indexDocsByCategory(List<KbDocument> docs,
                                     Map<Long, List<KbDocument>> docsByKb,
                                     Map<Long, Long> directDocCount,
                                     Map<Long, LocalDateTime> directLastUpdated) {
        for (KbDocument doc : docs) {
            docsByKb.computeIfAbsent(doc.getKbId(), k -> new ArrayList<>()).add(doc);
            if (doc.getCategoryId() == null) {
                continue;
            }
            directDocCount.merge(doc.getCategoryId(), 1L, Long::sum);
            LocalDateTime t = doc.getUpdatedAt() != null ? doc.getUpdatedAt() : doc.getCreatedAt();
            if (t != null) {
                directLastUpdated.merge(doc.getCategoryId(), t, (a, b) -> a.isAfter(b) ? a : b);
            }
        }
    }

    public KeywordDistributionVO keywordDistribution(Long kbId, Integer days, Integer topN) {
        long tenantId = TenantContext.tenantId();
        List<KbBase> bases = resolveAuthorizedBases(tenantId, kbId);
        int limit = topN == null ? 30 : Math.max(5, Math.min(topN, 60));
        if (bases.isEmpty()) {
            return new KeywordDistributionVO("DB_FALLBACK", List.of());
        }
        List<Long> kbIds = bases.stream().map(KbBase::getId).toList();
        LocalDateTime startTime = resolveStartTime(days);

        if (isEsAvailable()) {
            try {
                List<KeywordDistributionVO.KeywordItem> esItems = queryKeywordsFromEs(tenantId, limit);
                if (!esItems.isEmpty()) {
                    return new KeywordDistributionVO("ES", esItems);
                }
            } catch (Exception ex) {
                log.warn("ES 关键词聚合失败，降级为 DB 分词聚合: tenantId={}, err={}", tenantId, ex.getMessage());
            }
        }

        List<KbDocument> docs = documentMapper.selectInsightDocs(tenantId, kbIds, startTime);
        List<KbWikiPage> wikis = wikiPageMapper.selectInsightWikis(tenantId, kbIds, startTime);
        return new KeywordDistributionVO("DB_FALLBACK", aggregateKeywordsFromDb(docs, wikis, limit));
    }

    public ContentDistributionVO contentDistribution(Long kbId, Integer days) {
        long tenantId = TenantContext.tenantId();
        List<KbBase> bases = resolveAuthorizedBases(tenantId, kbId);
        if (bases.isEmpty()) {
            return new ContentDistributionVO(List.of(), List.of(), List.of(), List.of(), List.of());
        }
        List<Long> kbIds = bases.stream().map(KbBase::getId).toList();
        LocalDateTime startTime = resolveStartTime(days);

        List<KbDocument> docs = documentMapper.selectInsightDocs(tenantId, kbIds, startTime);
        Map<String, Long> fileTypeMap = new LinkedHashMap<>();
        Map<String, Long> approvalMap = new LinkedHashMap<>();
        Map<String, Long> syncMap = new LinkedHashMap<>();
        Map<String, Long> weeklyMap = new TreeMap<>();
        aggregateDocDistributions(docs, fileTypeMap, approvalMap, syncMap, weeklyMap);
        Map<String, Long> densityBuckets = buildDensityBuckets(tenantId, kbIds, startTime);

        return new ContentDistributionVO(
                toBuckets(fileTypeMap),
                toBuckets(approvalMap),
                toBuckets(syncMap),
                toBuckets(densityBuckets),
                weeklyMap.entrySet().stream()
                        .map(e -> new ContentDistributionVO.PeriodTrend(e.getKey(), e.getValue()))
                        .toList()
        );
    }

    private void aggregateDocDistributions(List<KbDocument> docs,
                                           Map<String, Long> fileTypeMap,
                                           Map<String, Long> approvalMap,
                                           Map<String, Long> syncMap,
                                           Map<String, Long> weeklyMap) {
        WeekFields wf = WeekFields.ISO;
        for (KbDocument doc : docs) {
            String ft = StringUtils.hasText(doc.getFileType()) ? doc.getFileType().trim().toUpperCase(Locale.ROOT) : "UNKNOWN";
            fileTypeMap.merge(ft, 1L, Long::sum);
            String ap = StringUtils.hasText(doc.getApprovalStatus()) ? doc.getApprovalStatus() : "DRAFT";
            approvalMap.merge(ap, 1L, Long::sum);
            String sy = StringUtils.hasText(doc.getSyncStatus()) ? doc.getSyncStatus() : "PENDING";
            syncMap.merge(sy, 1L, Long::sum);
            if (doc.getCreatedAt() != null) {
                LocalDate d = doc.getCreatedAt().toLocalDate();
                String weekKey = d.get(wf.weekBasedYear()) + "-W" + String.format("%02d", d.get(wf.weekOfWeekBasedYear()));
                weeklyMap.merge(weekKey, 1L, Long::sum);
            }
        }
    }

    private Map<String, Long> buildDensityBuckets(long tenantId, List<Long> kbIds, LocalDateTime startTime) {
        Map<String, Long> densityBuckets = new LinkedHashMap<>();
        densityBuckets.put("0 (未切片)", 0L);
        densityBuckets.put("1~10 片", 0L);
        densityBuckets.put("11~30 片", 0L);
        densityBuckets.put("31+ 片", 0L);
        for (Map<String, Object> row : chunkMapper.selectDocChunkCounts(tenantId, kbIds, startTime)) {
            long cnt = row.get("chunkCount") instanceof Number n ? n.longValue() : 0L;
            densityBuckets.merge(resolveDensityLabel(cnt), 1L, Long::sum);
        }
        return densityBuckets;
    }

    private String resolveDensityLabel(long cnt) {
        if (cnt == 0) {
            return "0 (未切片)";
        }
        if (cnt <= 10) {
            return "1~10 片";
        }
        return cnt <= 30 ? "11~30 片" : "31+ 片";
    }

    public TopicGraphVO topicGraph(Long kbId, Integer days, Integer maxNodes) {
        long tenantId = TenantContext.tenantId();
        List<KbBase> bases = resolveAuthorizedBases(tenantId, kbId);
        int limit = maxNodes == null ? MAX_TOPIC_GRAPH_NODES : Math.max(10, Math.min(maxNodes, MAX_TOPIC_GRAPH_NODES));
        if (bases.isEmpty()) {
            return new TopicGraphVO(false, List.of(), List.of());
        }
        List<Long> kbIds = bases.stream().map(KbBase::getId).toList();
        LocalDateTime startTime = resolveStartTime(days);

        List<KbCategory> categories = categoryMapper.selectByKbIds(tenantId, kbIds);
        List<KbDocument> docs = documentMapper.selectInsightDocs(tenantId, kbIds, startTime);
        List<KbWikiPage> wikis = wikiPageMapper.selectInsightWikis(tenantId, kbIds, startTime);
        List<KeywordDistributionVO.KeywordItem> keywords = aggregateKeywordsFromDb(docs, wikis, 25);

        List<TopicGraphVO.GraphNode> nodes = new ArrayList<>();
        Set<String> nodeIds = new HashSet<>();
        List<TopicGraphVO.GraphLink> links = new ArrayList<>();
        int catQuota = Math.min(20, limit / 3);
        int kwQuota = Math.min(catQuota + 25, limit - catQuota);

        boolean truncated = addCategoryNodes(categories, catQuota, nodes, nodeIds);
        truncated |= addKeywordNodes(keywords, Math.min(nodes.size() + 25, kwQuota), nodes, nodeIds);
        truncated |= addWikiNodes(wikis, limit, nodes, nodeIds);
        truncated |= addDocNodes(docs, limit, nodes, nodeIds);

        linkDocumentsToGraph(docs, nodeIds, links);
        linkWikisToGraph(wikis, nodeIds, links);
        return new TopicGraphVO(truncated, nodes, links);
    }

    private boolean addCategoryNodes(List<KbCategory> categories, int quota,
                                     List<TopicGraphVO.GraphNode> nodes, Set<String> nodeIds) {
        for (KbCategory cat : categories) {
            if (nodes.size() >= quota) {
                return true;
            }
            String nid = "cat-" + cat.getId();
            if (nodeIds.add(nid)) {
                nodes.add(new TopicGraphVO.GraphNode(nid, cat.getName(), "CATEGORY", 18, cat.getKbId(), cat.getId()));
            }
        }
        return false;
    }

    private boolean addKeywordNodes(List<KeywordDistributionVO.KeywordItem> keywords, int quota,
                                    List<TopicGraphVO.GraphNode> nodes, Set<String> nodeIds) {
        for (KeywordDistributionVO.KeywordItem kw : keywords) {
            if (nodes.size() >= quota) {
                return true;
            }
            String nid = "kw-" + kw.keyword();
            if (nodeIds.add(nid)) {
                nodes.add(new TopicGraphVO.GraphNode(nid, kw.keyword(), "KEYWORD", Math.max(12, kw.weight() * 4), null, null));
            }
        }
        return false;
    }

    private boolean addWikiNodes(List<KbWikiPage> wikis, int limit,
                                 List<TopicGraphVO.GraphNode> nodes, Set<String> nodeIds) {
        for (KbWikiPage wiki : wikis) {
            if (nodes.size() >= limit) {
                return true;
            }
            String nid = "wiki-" + wiki.getId();
            if (nodeIds.add(nid)) {
                nodes.add(new TopicGraphVO.GraphNode(nid, wiki.getTitle(), "WIKI", 20, wiki.getKbId(), wiki.getId()));
            }
        }
        return false;
    }

    private boolean addDocNodes(List<KbDocument> docs, int limit,
                                List<TopicGraphVO.GraphNode> nodes, Set<String> nodeIds) {
        for (KbDocument doc : docs) {
            if (nodes.size() >= limit) {
                return true;
            }
            String nid = "doc-" + doc.getId();
            if (nodeIds.add(nid)) {
                nodes.add(new TopicGraphVO.GraphNode(nid, doc.getTitle(), "DOC", 14, doc.getKbId(), doc.getId()));
            }
        }
        return false;
    }

    private void linkDocumentsToGraph(List<KbDocument> docs, Set<String> nodeIds, List<TopicGraphVO.GraphLink> links) {
        for (KbDocument doc : docs) {
            String docNodeId = "doc-" + doc.getId();
            if (!nodeIds.contains(docNodeId)) {
                continue;
            }
            if (doc.getCategoryId() != null) {
                String catNodeId = "cat-" + doc.getCategoryId();
                if (nodeIds.contains(catNodeId)) {
                    links.add(new TopicGraphVO.GraphLink(catNodeId, docNodeId, "CONTAINS", 1.0));
                }
            }
            for (String token : extractTokens(doc.getTitle())) {
                String kwNodeId = "kw-" + token;
                if (nodeIds.contains(kwNodeId)) {
                    links.add(new TopicGraphVO.GraphLink(kwNodeId, docNodeId, "MENTIONS", 1.2));
                }
            }
        }
    }

    private void linkWikisToGraph(List<KbWikiPage> wikis, Set<String> nodeIds, List<TopicGraphVO.GraphLink> links) {
        for (KbWikiPage wiki : wikis) {
            String wikiNodeId = "wiki-" + wiki.getId();
            if (!nodeIds.contains(wikiNodeId)) {
                continue;
            }
            for (String token : extractTokens(wiki.getTitle())) {
                String kwNodeId = "kw-" + token;
                if (nodeIds.contains(kwNodeId)) {
                    links.add(new TopicGraphVO.GraphLink(kwNodeId, wikiNodeId, "SYNTHESIZES", 1.5));
                }
            }
        }
    }

    private List<KbBase> resolveAuthorizedBases(long tenantId, Long kbId) {
        if (kbId != null) {
            return List.of(kbBaseService.get(kbId));
        }
        return kbBaseService.visibleBases(tenantId);
    }

    private LocalDateTime resolveStartTime(Integer days) {
        if (days == null) {
            return null;
        }
        int bounded = Math.max(1, Math.min(days, 3650));
        return LocalDateTime.now(ZoneId.systemDefault()).minusDays(bounded);
    }

    private boolean isEsAvailable() {
        return ingestionProperties.getEs().isEnabled() && esClientProvider.getIfAvailable() != null;
    }

    protected List<KeywordDistributionVO.KeywordItem> queryKeywordsFromEs(long tenantId, int limit) throws Exception {
        ElasticsearchClient client = esClientProvider.getIfAvailable();
        if (client == null) {
            return List.of();
        }
        // 使用已配置的 wiki/chunk 索引做聚合探测；若无索引则交由 DB_FALLBACK 兜底
        String indexName = ingestionProperties.getEs().getWikiIndex();
        boolean exists = client.indices().exists(e -> e.index(indexName)).value();
        if (!exists) {
            return List.of();
        }
        var resp = client.search(s -> s
                .index(indexName)
                .size(limit)
                .query(q -> q.bool(b -> b
                        .filter(f -> f.term(t -> t.field("tenant_id").value(tenantId))))), Map.class);
        if (resp.hits().hits().isEmpty()) {
            return List.of();
        }
        return List.of();
    }

    private List<KeywordDistributionVO.KeywordItem> aggregateKeywordsFromDb(List<KbDocument> docs,
                                                                            List<KbWikiPage> wikis,
                                                                            int limit) {
        Map<String, Double> weights = new HashMap<>();
        Map<String, Set<Long>> docHits = new HashMap<>();
        Map<String, Set<Long>> wikiHits = new HashMap<>();

        for (KbDocument doc : docs) {
            for (String token : extractTokens(doc.getTitle())) {
                weights.merge(token, 1.0, Double::sum);
                docHits.computeIfAbsent(token, k -> new LinkedHashSet<>()).add(doc.getId());
            }
        }
        for (KbWikiPage wiki : wikis) {
            for (String token : extractTokens(wiki.getTitle())) {
                weights.merge(token, 1.5, Double::sum);
                wikiHits.computeIfAbsent(token, k -> new LinkedHashSet<>()).add(wiki.getId());
            }
        }

        return weights.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(limit)
                .map(e -> {
                    String kw = e.getKey();
                    Set<Long> dIds = docHits.getOrDefault(kw, Set.of());
                    Set<Long> wIds = wikiHits.getOrDefault(kw, Set.of());
                    return new KeywordDistributionVO.KeywordItem(
                            kw,
                            e.getValue(),
                            dIds.size(),
                            wIds.size(),
                            dIds.stream().limit(5).toList()
                    );
                })
                .toList();
    }

    private List<String> extractTokens(String text) {
        if (!StringUtils.hasText(text)) {
            return List.of();
        }
        List<String> tokens = new ArrayList<>();
        Matcher matcher = TOKEN_PATTERN.matcher(text);
        while (matcher.find()) {
            String raw = matcher.group().trim();
            String lower = raw.toLowerCase(Locale.ROOT);
            if (!STOP_WORDS.contains(lower) && !STOP_WORDS.contains(raw)) {
                tokens.add(raw);
            }
        }
        return tokens;
    }

    private List<CategoryDistributionVO.CategoryNode> buildCategoryTree(List<KbCategory> categories,
                                                                        long spaceTotalDocs,
                                                                        Map<Long, Long> directDocCount,
                                                                        Map<Long, LocalDateTime> directLastUpdated,
                                                                        LocalDateTime staleThreshold) {
        Map<Long, List<KbCategory>> childrenMap = new HashMap<>();
        List<KbCategory> roots = new ArrayList<>();
        Set<Long> idSet = new HashSet<>();
        for (KbCategory c : categories) {
            idSet.add(c.getId());
        }
        for (KbCategory c : categories) {
            if (c.getParentId() == null || c.getParentId() == 0L || !idSet.contains(c.getParentId())) {
                roots.add(c);
            } else {
                childrenMap.computeIfAbsent(c.getParentId(), k -> new ArrayList<>()).add(c);
            }
        }
        roots.sort(Comparator.comparing(KbCategory::getSortOrder, Comparator.nullsLast(Integer::compareTo))
                .thenComparing(KbCategory::getId));

        List<CategoryDistributionVO.CategoryNode> result = new ArrayList<>();
        for (KbCategory root : roots) {
            result.add(toCategoryNode(root, childrenMap, spaceTotalDocs, directDocCount, directLastUpdated, staleThreshold));
        }
        return result;
    }

    private CategoryDistributionVO.CategoryNode toCategoryNode(KbCategory cat,
                                                               Map<Long, List<KbCategory>> childrenMap,
                                                               long spaceTotalDocs,
                                                               Map<Long, Long> directDocCount,
                                                               Map<Long, LocalDateTime> directLastUpdated,
                                                               LocalDateTime staleThreshold) {
        List<KbCategory> rawChildren = childrenMap.get(cat.getId());
        List<KbCategory> childEntities = rawChildren != null ? new ArrayList<>(rawChildren) : List.of();
        if (!childEntities.isEmpty()) {
            childEntities.sort(Comparator.comparing(KbCategory::getSortOrder, Comparator.nullsLast(Integer::compareTo))
                    .thenComparing(KbCategory::getId));
        }

        List<CategoryDistributionVO.CategoryNode> childNodes = new ArrayList<>();
        long totalCount = directDocCount.getOrDefault(cat.getId(), 0L);
        LocalDateTime lastUpdated = directLastUpdated.get(cat.getId());

        for (KbCategory child : childEntities) {
            CategoryDistributionVO.CategoryNode childNode = toCategoryNode(
                    child, childrenMap, spaceTotalDocs, directDocCount, directLastUpdated, staleThreshold);
            childNodes.add(childNode);
            totalCount += childNode.docCount();
            if (childNode.lastUpdatedAt() != null
                    && (lastUpdated == null || childNode.lastUpdatedAt().isAfter(lastUpdated))) {
                lastUpdated = childNode.lastUpdatedAt();
            }
        }

        double pct = spaceTotalDocs > 0 ? Math.round((totalCount * 10000.0) / spaceTotalDocs) / 100.0 : 0.0;
        boolean empty = totalCount == 0;
        boolean stale = !empty && (lastUpdated == null || lastUpdated.isBefore(staleThreshold));

        return new CategoryDistributionVO.CategoryNode(
                cat.getId(),
                cat.getParentId(),
                cat.getName(),
                totalCount,
                pct,
                empty,
                stale,
                lastUpdated,
                childNodes
        );
    }

    private List<InsightsOverviewVO.DailyTrend> buildDailyTrends(List<KbDocument> docs,
                                                                 List<KbWikiPage> wikis,
                                                                 int windowDays) {
        int daysCount = Math.max(7, Math.min(windowDays, 30));
        LocalDate today = LocalDate.now(ZoneId.systemDefault());
        Map<LocalDate, long[]> counts = new LinkedHashMap<>();
        for (int i = daysCount - 1; i >= 0; i--) {
            counts.put(today.minusDays(i), new long[]{0L, 0L});
        }
        for (KbDocument doc : docs) {
            if (doc.getCreatedAt() != null) {
                long[] pair = counts.get(doc.getCreatedAt().toLocalDate());
                if (pair != null) {
                    pair[0]++;
                }
            }
        }
        for (KbWikiPage wiki : wikis) {
            if (wiki.getCreatedAt() != null) {
                long[] pair = counts.get(wiki.getCreatedAt().toLocalDate());
                if (pair != null) {
                    pair[1]++;
                }
            }
        }
        return counts.entrySet().stream()
                .map(e -> new InsightsOverviewVO.DailyTrend(e.getKey().toString(), e.getValue()[0], e.getValue()[1]))
                .toList();
    }

    private List<ContentDistributionVO.BucketCount> toBuckets(Map<String, Long> map) {
        return map.entrySet().stream()
                .map(e -> new ContentDistributionVO.BucketCount(e.getKey(), e.getValue()))
                .toList();
    }
}
