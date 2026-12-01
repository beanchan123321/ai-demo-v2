package com.aidemo.api.aigateway.service;

import com.aidemo.api.aigateway.entity.AiCallAudit;
import com.aidemo.api.aigateway.mapper.AiCallAuditMapper;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AiCallAuditServiceTest {

    @Mock
    private AiCallAuditMapper auditMapper;

    @Mock
    private SnowflakeIdGenerator idGenerator;

    @Test
    void auditEntityContainsNoPromptOrResponsePlaintextFields() {
        List<String> fieldNames = Arrays.stream(AiCallAudit.class.getDeclaredFields())
                .map(Field::getName)
                .toList();
        assertFalse(fieldNames.contains("prompt"));
        assertFalse(fieldNames.contains("response"));
        assertFalse(fieldNames.contains("content"));
        assertFalse(fieldNames.contains("errorMsg"));
    }

    @Test
    void recordAuditAsyncSwallowsDatabaseFailures() {
        when(idGenerator.nextId()).thenReturn(1001L);
        doThrow(new RuntimeException("db down")).when(auditMapper).insert(any());

        AiCallAuditService service = new AiCallAuditService(auditMapper, idGenerator);
        assertDoesNotThrow(() -> service.recordAuditAsync(
                1L, 99L, "tr-1", "chat-strong", "CHAT",
                500, 200, 320L, "SUCCESS", "NONE", null));
    }

    @Test
    void buildsCostAndOverviewWithP95AndTenantIsolation() {
        when(idGenerator.nextId()).thenReturn(1002L);
        AiCallAuditService service = new AiCallAuditService(auditMapper, idGenerator);

        service.recordAuditAsync(2L, 88L, "tr-2", "chat-strong", "CHAT",
                1000, 500, 410L, "BLOCKED", "BLOCK", "GUARDRAIL_HIT");
        ArgumentCaptor<AiCallAudit> captor = ArgumentCaptor.forClass(AiCallAudit.class);
        verify(auditMapper).insert(captor.capture());

        AiCallAudit saved = captor.getValue();
        assertEquals(2L, saved.getTenantId());
        assertEquals(1500, saved.getTotalTokens());
        assertEquals(new BigDecimal("0.050000"), saved.getEstimatedCost());
        assertEquals("BLOCKED", saved.getStatus());
        assertEquals("BLOCK", saved.getGuardrailAction());

        when(auditMapper.selectOverview(eq(2L), any())).thenReturn(Map.of(
                "totalCalls", 20L,
                "totalTokens", 15000L,
                "totalPromptTokens", 10000L,
                "totalCompletionTokens", 5000L,
                "totalCost", new BigDecimal("0.250000"),
                "failedCalls", 1L,
                "guardrailHits", 2L
        ));
        when(auditMapper.selectLatencies(eq(2L), any())).thenReturn(List.of(100L, 200L, 300L, 400L, 500L, 1200L));
        when(auditMapper.selectDailyTrend(eq(2L), any())).thenReturn(List.of());
        when(auditMapper.selectModelBreakdown(eq(2L), any())).thenReturn(List.of());

        Map<String, Object> overview = service.overview(2L, 7);
        assertEquals(20L, overview.get("totalCalls"));
        assertEquals(1200L, overview.get("p95LatencyMs"));
        assertEquals(5.0, overview.get("failureRate"));
        assertEquals(2L, overview.get("guardrailHits"));
        assertTrue(overview.containsKey("dailyTrend"));
    }
}
