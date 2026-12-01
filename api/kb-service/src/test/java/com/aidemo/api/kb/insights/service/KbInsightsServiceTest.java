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
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.insights.vo.CategoryDistributionVO;
import com.aidemo.api.kb.insights.vo.ContentDistributionVO;
import com.aidemo.api.kb.insights.vo.InsightsOverviewVO;
import com.aidemo.api.kb.insights.vo.KeywordDistributionVO;
import com.aidemo.api.kb.insights.vo.TopicGraphVO;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KbInsightsServiceTest {

    private static final long TENANT = 1L;
    private static final long USER = 100L;

    @Mock
    private KbBaseService kbBaseService;
    @Mock
    private KbCategoryMapper categoryMapper;
    @Mock
    private KbDocumentMapper documentMapper;
    @Mock
    private KbChunkMapper chunkMapper;
    @Mock
    private KbWikiPageMapper wikiPageMapper;
    @Mock
    private ObjectProvider<ElasticsearchClient> esClientProvider;

    private IngestionProperties properties;
    private KbInsightsService service;

    @BeforeEach
    void setUp() {
        properties = new IngestionProperties();
        properties.getEs().setEnabled(false);
        service = new KbInsightsService(
                kbBaseService, categoryMapper, documentMapper, chunkMapper, wikiPageMapper, properties, esClientProvider);
        TenantContext.set(new TenantContext.Ctx(TENANT, USER, Set.of()));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void overviewAndCategoryAndContent_shouldAggregateAuthorizedSpaces() {
        KbBase base = base(10L, "研发知识库");
        when(kbBaseService.visibleBases(TENANT)).thenReturn(List.of(base));

        KbCategory root = category(100L, 10L, 0L, "架构设计");
        KbCategory emptyCat = category(101L, 10L, 100L, "空白子分类");
        when(categoryMapper.selectByKbIds(TENANT, List.of(10L))).thenReturn(List.of(root, emptyCat));

        KbDocument d1 = doc(1001L, 10L, 100L, "微服务网关熔断策略", "md", "APPROVED", "SYNCED", LocalDateTime.now().minusDays(2));
        KbDocument d2 = doc(1002L, 10L, 100L, "Spring AI 多模型路由", "pdf", "PENDING", "FAILED", LocalDateTime.now().minusDays(40));
        when(documentMapper.selectInsightDocs(eq(TENANT), eq(List.of(10L)), any())).thenReturn(List.of(d1, d2));

        KbWikiPage w1 = wiki(2001L, 10L, "微服务网关", "APPROVED");
        when(wikiPageMapper.selectInsightWikis(eq(TENANT), eq(List.of(10L)), any())).thenReturn(List.of(w1));
        when(chunkMapper.countByKbIds(eq(TENANT), eq(List.of(10L)), any())).thenReturn(15L);
        when(chunkMapper.selectDocChunkCounts(eq(TENANT), eq(List.of(10L)), any()))
                .thenReturn(List.of(Map.of("docId", 1001L, "chunkCount", 15L), Map.of("docId", 1002L, "chunkCount", 0L)));

        InsightsOverviewVO overview = service.overview(null, 30);
        assertEquals(2L, overview.totalDocuments());
        assertEquals(1L, overview.publishedWikis());
        assertEquals(1L, overview.coveredCategories());
        assertEquals(2L, overview.totalCategories());
        assertEquals(15L, overview.totalChunks());
        assertEquals(1L, overview.recentDocs7d());

        CategoryDistributionVO catDist = service.categoryDistribution(null, null);
        assertEquals(1, catDist.items().size());
        CategoryDistributionVO.CategoryNode rootNode = catDist.items().getFirst().categories().getFirst();
        assertEquals(2L, rootNode.docCount());
        assertFalse(rootNode.empty());
        assertTrue(rootNode.children().getFirst().empty());

        ContentDistributionVO contentDist = service.contentDistribution(null, null);
        assertEquals(2, contentDist.fileTypes().size());
        assertEquals(4, contentDist.chunkDensity().size());
    }

    @Test
    void emptyVisibleSpaces_shouldReturnSafeZeroState() {
        when(kbBaseService.visibleBases(TENANT)).thenReturn(List.of());

        InsightsOverviewVO overview = service.overview(null, 7);
        assertEquals(0L, overview.totalDocuments());
        assertTrue(service.categoryDistribution(null, null).items().isEmpty());
        assertEquals("DB_FALLBACK", service.keywordDistribution(null, null, 20).sourceMode());
        assertTrue(service.topicGraph(null, null, 80).nodes().isEmpty());
    }

    @Test
    void keywordDistribution_shouldFallbackToDbWhenEsDisabled() {
        KbBase base = base(10L, "研发知识库");
        when(kbBaseService.get(10L)).thenReturn(base);

        KbDocument d1 = doc(1001L, 10L, 100L, "Milvus 向量检索调优", "md", "APPROVED", "SYNCED", LocalDateTime.now());
        KbWikiPage w1 = wiki(2001L, 10L, "Milvus 索引词条", "APPROVED");
        when(documentMapper.selectInsightDocs(eq(TENANT), eq(List.of(10L)), any())).thenReturn(List.of(d1));
        when(wikiPageMapper.selectInsightWikis(eq(TENANT), eq(List.of(10L)), any())).thenReturn(List.of(w1));

        KeywordDistributionVO vo = service.keywordDistribution(10L, null, 10);
        assertEquals("DB_FALLBACK", vo.sourceMode());
        assertFalse(vo.keywords().isEmpty());
        assertEquals("Milvus", vo.keywords().getFirst().keyword());
    }

    @Test
    void topicGraph_shouldEnforceMax80NodesCap() {
        KbBase base = base(10L, "海量知识库");
        when(kbBaseService.get(10L)).thenReturn(base);

        List<KbCategory> cats = new ArrayList<>();
        for (int i = 1; i <= 30; i++) {
            cats.add(category(100L + i, 10L, 0L, "分类" + i));
        }
        List<KbDocument> docs = new ArrayList<>();
        for (int i = 1; i <= 120; i++) {
            docs.add(doc(1000L + i, 10L, 101L, "TopicAlpha 文档编号" + i, "md", "APPROVED", "SYNCED", LocalDateTime.now()));
        }
        when(categoryMapper.selectByKbIds(TENANT, List.of(10L))).thenReturn(cats);
        when(documentMapper.selectInsightDocs(eq(TENANT), eq(List.of(10L)), any())).thenReturn(docs);
        when(wikiPageMapper.selectInsightWikis(eq(TENANT), eq(List.of(10L)), any())).thenReturn(List.of());

        TopicGraphVO graph = service.topicGraph(10L, null, 200);
        assertTrue(graph.truncated());
        assertTrue(graph.nodes().size() <= KbInsightsService.MAX_TOPIC_GRAPH_NODES);
        Set<String> nodeIds = graph.nodes().stream().map(TopicGraphVO.GraphNode::id).collect(java.util.stream.Collectors.toSet());
        assertTrue(graph.links().stream().allMatch(l -> nodeIds.contains(l.source()) && nodeIds.contains(l.target())));
    }

    @Test
    void crossTenantOrForbiddenKb_shouldThrowForbidden() {
        when(kbBaseService.get(999L)).thenThrow(new BusinessException(403, "无权访问该知识库空间"));
        assertThrows(BusinessException.class, () -> service.overview(999L, 30));
    }

    private KbBase base(long id, String name) {
        KbBase b = new KbBase();
        b.setId(id);
        b.setTenantId(TENANT);
        b.setName(name);
        return b;
    }

    private KbCategory category(long id, long kbId, long parentId, String name) {
        KbCategory c = new KbCategory();
        c.setId(id);
        c.setTenantId(TENANT);
        c.setKbId(kbId);
        c.setParentId(parentId);
        c.setName(name);
        c.setSortOrder(1);
        return c;
    }

    private KbDocument doc(long id, long kbId, long catId, String title, String ft,
                           String approvalStatus, String syncStatus, LocalDateTime createdAt) {
        KbDocument d = new KbDocument();
        d.setId(id);
        d.setTenantId(TENANT);
        d.setKbId(kbId);
        d.setCategoryId(catId);
        d.setTitle(title);
        d.setFileType(ft);
        d.setApprovalStatus(approvalStatus);
        d.setSyncStatus(syncStatus);
        d.setCreatedAt(createdAt);
        d.setUpdatedAt(createdAt);
        return d;
    }

    private KbWikiPage wiki(long id, long kbId, String title, String status) {
        KbWikiPage w = new KbWikiPage();
        w.setId(id);
        w.setTenantId(TENANT);
        w.setKbId(kbId);
        w.setTitle(title);
        w.setApprovalStatus(status);
        w.setCreatedAt(LocalDateTime.now());
        w.setUpdatedAt(LocalDateTime.now());
        return w;
    }
}
