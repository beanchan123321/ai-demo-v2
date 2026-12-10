package com.aidemo.api.warehouse.semantic;

import com.aidemo.api.warehouse.semantic.metadata.entity.SemDimension;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemMetric;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemDimensionMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemMetricMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemModelMapper;
import com.aidemo.api.warehouse.semantic.metadata.service.SemanticApprovalStatus;
import com.aidemo.api.warehouse.semantic.metadata.service.SemanticMetadataEvent;
import com.aidemo.api.warehouse.semantic.sync.KbSemanticRetrievalClient;
import com.aidemo.api.warehouse.semantic.sync.SemanticCacheService;
import com.aidemo.api.warehouse.semantic.sync.SemanticIndexSyncListener;
import com.aidemo.api.warehouse.semantic.sync.SemanticRetrievalClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SemanticSyncAndFallbackTest {

    @Mock
    private SemModelMapper modelMapper;
    @Mock
    private SemDimensionMapper dimensionMapper;
    @Mock
    private SemMetricMapper metricMapper;
    @Mock
    private SemanticRetrievalClient retrievalClient;

    @Test
    void listenerShouldRefreshCacheAndPushMetricOnUpsert() {
        SemanticCacheService cacheService = mock(SemanticCacheService.class);
        SemanticIndexSyncListener listener = new SemanticIndexSyncListener(
                cacheService, retrievalClient, modelMapper, dimensionMapper, metricMapper, new ObjectMapper());

        SemMetric metric = new SemMetric();
        metric.setId(501L);
        metric.setCode("high_risk_audit_cnt");
        metric.setName("高风险审计次数");
        metric.setModelId(10L);
        metric.setSynonymsJson("[\"高危审计数\",\"高风险操作量\"]");
        metric.setApprovalStatus(SemanticApprovalStatus.PUBLISHED);
        when(metricMapper.selectById(501L)).thenReturn(metric);

        listener.onMetadataChanged(new SemanticMetadataEvent(
                SemanticMetadataEvent.TYPE_METRIC, 501L, "high_risk_audit_cnt", SemanticMetadataEvent.ACTION_UPSERT));

        verify(cacheService).refreshAllCaches();
        verify(retrievalClient).upsertDocs(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void clientShouldFallbackToRedisOrDbWhenKbServiceUnavailable() {
        SemanticCacheService cacheService = new SemanticCacheService(
                modelMapper, dimensionMapper, metricMapper, new ObjectMapper());
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        HashOperations<String, Object, Object> hashOps = mock(HashOperations.class);
        when(redis.opsForHash()).thenReturn(hashOps);
        ReflectionTestUtils.setField(cacheService, "stringRedisTemplate", redis);

        SemMetric metric = new SemMetric();
        metric.setId(501L);
        metric.setCode("high_risk_audit_cnt");
        metric.setName("高风险审计次数");
        metric.setModelId(10L);
        metric.setSynonymsJson("[\"高危审计\"]");
        when(metricMapper.selectList(null, null, SemanticApprovalStatus.PUBLISHED)).thenReturn(List.of(metric));

        SemDimension dim = new SemDimension();
        dim.setId(601L);
        dim.setCode("dept_name");
        dim.setName("部门名称");
        dim.setModelId(10L);

        // Point to unreachable localhost port to force fallback
        KbSemanticRetrievalClient client = new KbSemanticRetrievalClient(
                cacheService, new ObjectMapper(), "http://127.0.0.1:19999", "test-secret");

        List<SemanticRetrievalClient.SemanticHit> hits = client.search("高危审计", List.of("METRIC"), 5);
        assertFalse(hits.isEmpty());
        assertEquals("high_risk_audit_cnt", hits.get(0).code());
        assertEquals("FALLBACK_LOCAL", hits.get(0).source());

        boolean pushed = client.upsertDocs(List.of(new SemanticRetrievalClient.SemanticDocPayload(
                "METRIC:501", "METRIC", "high_risk_audit_cnt", 10L, "高风险审计次数",
                null, List.of("高危审计"), List.of(), null, "PUBLISHED")));
        assertFalse(pushed);
        verify(hashOps).put(eq(SemanticCacheService.KEY_SYNC_PENDING), eq("METRIC:501"), anyString());
    }
}
