package com.aidemo.api.kb.internal.semantic;

import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

class InternalKbSemanticControllerTest {

    @Test
    void semanticCollectionAndIndexMustBeIsolatedFromKbCollections() {
        IngestionProperties props = new IngestionProperties();
        assertNotEquals(props.getMilvus().getCollection(), SemanticIndexDtos.MILVUS_COLLECTION);
        assertNotEquals(props.getEs().getChunkIndex(), SemanticIndexDtos.ES_INDEX);
        assertNotEquals(props.getEs().getWikiIndex(), SemanticIndexDtos.ES_INDEX);
    }

    @Test
    void controllerShouldRejectMissingAuthOrInvalidBizScene() {
        SemanticLayerStoreService storeService = mock(SemanticLayerStoreService.class);
        InternalKbSemanticController controller = new InternalKbSemanticController(storeService);

        MockHttpServletRequest unauthReq = new MockHttpServletRequest();
        SemanticIndexDtos.SearchReq req = new SemanticIndexDtos.SearchReq(
                SemanticIndexDtos.BIZ_SCENE_SEMANTIC_LAYER, "高风险审计", List.of("METRIC"), 5);
        assertThrows(BusinessException.class, () -> controller.search(req, unauthReq));

        MockHttpServletRequest badSceneReq = new MockHttpServletRequest();
        badSceneReq.addHeader("X-Operator-Id", "1");
        SemanticIndexDtos.SearchReq wrongScene = new SemanticIndexDtos.SearchReq(
                "KB_DOC", "高风险审计", List.of("METRIC"), 5);
        assertThrows(BusinessException.class, () -> controller.search(wrongScene, badSceneReq));
    }

    @Test
    void storeServiceShouldDegradeGracefullyWhenEnginesDisabled() {
        IngestionProperties props = new IngestionProperties();
        props.getEs().setEnabled(false);
        props.getMilvus().setEnabled(false);
        AiGatewayClient aiGatewayClient = mock(AiGatewayClient.class);

        SemanticLayerStoreService store = new SemanticLayerStoreService(props, aiGatewayClient);
        SemanticIndexDtos.SearchResp resp = store.search(1L, new SemanticIndexDtos.SearchReq(
                SemanticIndexDtos.BIZ_SCENE_SEMANTIC_LAYER, "活跃用户", List.of("METRIC"), 10));

        assertEquals(SemanticIndexDtos.BIZ_SCENE_SEMANTIC_LAYER, resp.bizScene());
        assertEquals(SemanticIndexDtos.MILVUS_COLLECTION, resp.collectionName());
        assertEquals(SemanticIndexDtos.ES_INDEX, resp.indexName());
        assertFalse(resp.degraded());
        assertEquals(0, resp.hits().size());
    }

    @Test
    void storeServiceShouldRejectInvalidDocTypeAndDocId() {
        IngestionProperties props = new IngestionProperties();
        SemanticLayerStoreService store = new SemanticLayerStoreService(props, mock(AiGatewayClient.class));
        assertThrows(BusinessException.class, () -> store.delete(List.of("bad\"id")));
        assertThrows(BusinessException.class, () -> store.search(1L, new SemanticIndexDtos.SearchReq(
                SemanticIndexDtos.BIZ_SCENE_SEMANTIC_LAYER, "test", List.of("INVALID_TYPE"), 5)));
    }
}
