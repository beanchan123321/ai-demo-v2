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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KbEntityRecallServiceTest {

    private static final long TENANT = 1L;
    private static final String TYPE = "Product";

    @Mock
    private KbRetrievalService retrievalService;
    @Mock
    private RetrievalStoreClient storeClient;
    @Mock
    private AiGatewayClient aiGatewayClient;
    @Mock
    private KbWikiPageMapper wikiPageMapper;
    @Mock
    private KbChunkEntityMapper chunkEntityMapper;

    private IngestionProperties props;
    private KbEntityRecallService service;

    @BeforeEach
    void setUp() {
        props = new IngestionProperties();
        service = new KbEntityRecallService(retrievalService, storeClient, aiGatewayClient, props,
                wikiPageMapper, chunkEntityMapper);
    }

    private void unscopedAccess() {
        when(retrievalService.resolveScopedAccess(TENANT, null))
                .thenReturn(new KbRetrievalService.ScopedAccess(false, null, null, Set.of()));
    }

    private void wikiHits(RetrievalDtos.WikiHit... hits) {
        when(storeClient.searchWiki(anyLong(), any(), any(), any(), anyString(), anyInt()))
                .thenReturn(List.of(hits));
        when(retrievalService.filterReadableWikiHits(anyLong(), any(), anyList()))
                .thenAnswer(inv -> inv.getArgument(2));
    }

    private void embedding() {
        AiGatewayClient.EmbeddingResult emb = new AiGatewayClient.EmbeddingResult();
        emb.setVectors(List.of(new float[]{0.1f, 0.2f}));
        when(aiGatewayClient.embed(anyLong(), anyString(), anyList())).thenReturn(emb);
    }

    private static RetrievalDtos.ChunkCandidate chunk(long chunkId, long docId) {
        return new RetrievalDtos.ChunkCandidate(chunkId, docId, "c", "w", 0, 1, 0.5d);
    }

    private static KbChunkEntityMapper.Row row(long chunkId, long docId, String entityId, String kind) {
        KbChunkEntityMapper.Row r = new KbChunkEntityMapper.Row();
        r.setChunkId(chunkId);
        r.setDocId(docId);
        r.setEntityId(entityId);
        r.setIdKind(kind);
        return r;
    }

    private EntityRecallDtos.EntityRecallRequest req(Integer topK) {
        return new EntityRecallDtos.EntityRecallRequest(null, "带 Wi-Fi 的手机", TYPE, topK, null, null);
    }

    @Test
    void unionOfThreePathsShouldDedupEntityIdsAndKeepWikiFirst() {
        unscopedAccess();
        embedding();
        wikiHits(new RetrievalDtos.WikiHit(11L, "t", "s", 0.9d));
        KbWikiPage page = new KbWikiPage();
        page.setId(11L);
        page.setEntityType(TYPE);
        page.setEntityIds("[\"sku-1\",\"sku-2\"]");
        when(wikiPageMapper.selectByIds(eq(TENANT), anyList())).thenReturn(List.of(page));
        when(storeClient.searchBm25(anyLong(), any(), any(), any(), any(), any(), any(), anyString(), anyInt()))
                .thenReturn(List.of(chunk(101L, 7L), chunk(102L, 7L)));
        when(storeClient.searchVector(anyLong(), any(), any(), any(), any(), any(), any(), any(float[].class), anyInt()))
                .thenReturn(List.of(chunk(102L, 7L), chunk(103L, 8L)));
        when(chunkEntityMapper.selectByChunkIds(eq(TENANT), eq(TYPE), anyList())).thenReturn(List.of(
                row(101L, 7L, "sku-2", "PRIMARY_KEY"),
                row(102L, 7L, "sku-3", "PRIMARY_KEY"),
                row(103L, 8L, "sku-1", "PRIMARY_KEY")));

        EntityRecallDtos.EntityRecallResult result = service.recall(TENANT, Set.of(), req(100));

        assertEquals(List.of("sku-1", "sku-2", "sku-3"), result.entityIds());
        assertEquals(3, result.totalBeforeTruncate());
        assertFalse(result.truncated());
        assertEquals(EntityRecallDtos.ID_KIND_PRIMARY_KEY, result.idKind());
        assertEquals(1, result.wikiCount());
        assertEquals(2, result.bm25Count());
        assertEquals(2, result.vectorCount());
        assertTrue(result.citations().stream().anyMatch(c -> "WIKI".equals(c.kind()) && c.id() == 11L));
        assertTrue(result.citations().stream().anyMatch(c -> "CHUNK".equals(c.kind()) && c.id() == 7L));
    }

    @Test
    void saturatedPathShouldMarkTruncated() {
        unscopedAccess();
        embedding();
        when(storeClient.searchWiki(anyLong(), any(), any(), any(), anyString(), anyInt())).thenReturn(List.of());
        List<RetrievalDtos.ChunkCandidate> full = new ArrayList<>(
                IntStream.rangeClosed(1, 3).mapToObj(i -> chunk(i, 1L)).toList());
        when(storeClient.searchBm25(anyLong(), any(), any(), any(), any(), any(), any(), anyString(), anyInt()))
                .thenReturn(full);
        when(storeClient.searchVector(anyLong(), any(), any(), any(), any(), any(), any(), any(float[].class), anyInt()))
                .thenReturn(List.of());
        when(chunkEntityMapper.selectByChunkIds(eq(TENANT), eq(TYPE), anyList())).thenReturn(List.of());

        EntityRecallDtos.EntityRecallResult result = service.recall(TENANT, Set.of(), req(3));

        assertTrue(result.truncated(), "任一路命中数达到 topK 即视为触顶");
        assertEquals(3, result.topK());
    }

    @Test
    void topKShouldBeClampedToConfiguredMax() {
        unscopedAccess();
        embedding();
        when(storeClient.searchWiki(anyLong(), any(), any(), any(), anyString(), anyInt())).thenReturn(List.of());
        when(storeClient.searchBm25(anyLong(), any(), any(), any(), any(), any(), any(), anyString(), anyInt()))
                .thenReturn(List.of());
        when(storeClient.searchVector(anyLong(), any(), any(), any(), any(), any(), any(), any(float[].class), anyInt()))
                .thenReturn(List.of());

        EntityRecallDtos.EntityRecallResult result = service.recall(TENANT, Set.of(), req(5000));

        assertEquals(props.getRetrieval().getEntityRecallMaxTopK(), result.topK());
        assertTrue(result.entityIds().isEmpty());
    }

    @Test
    void candidateNameWikiEntitiesShouldBeFlaggedForResolution() {
        unscopedAccess();
        embedding();
        wikiHits(new RetrievalDtos.WikiHit(21L, "t", "s", 0.9d));
        KbWikiPage page = new KbWikiPage();
        page.setId(21L);
        page.setEntityType("Employee");
        page.setEntityIds("[\"张伟\"]");
        when(wikiPageMapper.selectByIds(eq(TENANT), anyList())).thenReturn(List.of(page));
        when(storeClient.searchBm25(anyLong(), any(), any(), any(), any(), any(), any(), anyString(), anyInt()))
                .thenReturn(List.of());
        when(storeClient.searchVector(anyLong(), any(), any(), any(), any(), any(), any(), any(float[].class), anyInt()))
                .thenReturn(List.of());

        EntityRecallDtos.EntityRecallResult result = service.recall(TENANT, Set.of(),
                new EntityRecallDtos.EntityRecallRequest(null, "张伟的部门", "Employee", 50, null, "CANDIDATE_NAME"));

        assertEquals(EntityRecallDtos.ID_KIND_CANDIDATE_NAME, result.idKind());
        assertEquals(List.of("张伟"), result.entityIds());
    }

    @Test
    void wikiPageOfOtherEntityTypeShouldBeIgnored() {
        unscopedAccess();
        embedding();
        wikiHits(new RetrievalDtos.WikiHit(31L, "t", "s", 0.9d));
        KbWikiPage page = new KbWikiPage();
        page.setId(31L);
        page.setEntityType("Order");
        page.setEntityIds("[\"o-1\"]");
        when(wikiPageMapper.selectByIds(eq(TENANT), anyList())).thenReturn(List.of(page));
        when(storeClient.searchBm25(anyLong(), any(), any(), any(), any(), any(), any(), anyString(), anyInt()))
                .thenReturn(List.of());
        when(storeClient.searchVector(anyLong(), any(), any(), any(), any(), any(), any(), any(float[].class), anyInt()))
                .thenReturn(List.of());

        assertTrue(service.recall(TENANT, Set.of(), req(10)).entityIds().isEmpty());
    }

    @Test
    void noVisibleKbShouldReturnEmptyWithoutQueryingStores() {
        when(retrievalService.resolveScopedAccess(TENANT, null))
                .thenReturn(new KbRetrievalService.ScopedAccess(true, List.of(), List.of(), Set.of()));

        EntityRecallDtos.EntityRecallResult result = service.recall(TENANT, Set.of(), req(10));

        assertTrue(result.entityIds().isEmpty());
        verify(storeClient, never()).searchWiki(anyLong(), any(), any(), any(), anyString(), anyInt());
    }

    @Test
    void blankQueryOrEntityTypeShouldBeRejected() {
        assertThrows(BusinessException.class, () -> service.recall(TENANT, Set.of(),
                new EntityRecallDtos.EntityRecallRequest(null, " ", TYPE, 10, null, null)));
        assertThrows(BusinessException.class, () -> service.recall(TENANT, Set.of(),
                new EntityRecallDtos.EntityRecallRequest(null, "q", null, 10, null, null)));
    }

    @Test
    void malformedWikiEntityIdsShouldBeIgnored() {
        assertTrue(KbEntityRecallService.parseEntityIds("not-json").isEmpty());
        assertTrue(KbEntityRecallService.parseEntityIds(null).isEmpty());
        assertEquals(List.of("a", "b"), KbEntityRecallService.parseEntityIds("[\" a\",\"\",\"b\"]"));
    }
}

