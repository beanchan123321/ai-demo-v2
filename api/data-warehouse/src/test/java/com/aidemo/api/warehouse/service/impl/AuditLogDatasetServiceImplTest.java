package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.config.DorisReadOnlyJdbcClient;
import com.aidemo.api.warehouse.service.DataIntelligenceService;
import com.aidemo.api.warehouse.vo.AuditLogPageQuery;
import com.aidemo.api.warehouse.vo.AuditLogRecordVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.PageResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("AuditLogDatasetServiceImpl 参数化只读查询单元测试")
class AuditLogDatasetServiceImplTest {

    @Mock
    private DorisReadOnlyJdbcClient dorisJdbcClient;
    @Mock
    private JdbcTemplate jdbcTemplate;
    @Mock
    private DataIntelligenceService dataIntelligenceService;

    private AuditLogDatasetServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AuditLogDatasetServiceImpl(dorisJdbcClient, dataIntelligenceService);
    }

    @Test
    @DisplayName("分页查询使用参数化 SQL 且钳制 pageSize <= 100")
    @SuppressWarnings("unchecked")
    void pageUsesParameterizedSqlAndClampsPageSize() {
        when(dorisJdbcClient.getJdbcTemplate()).thenReturn(jdbcTemplate);
        when(jdbcTemplate.queryForObject(anyString(), eq(Long.class), any(Object[].class))).thenReturn(1L);
        AuditLogRecordVO row = new AuditLogRecordVO();
        row.setId(100L);
        row.setRiskLevel("HIGH");
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), any(Object[].class))).thenReturn(List.of(row));

        AuditLogPageQuery q = new AuditLogPageQuery();
        q.setPageNum(1);
        q.setPageSize(999);
        q.setRiskLevel("high");
        q.setResourceType("SYS_USER");
        q.setTraceId("trace-123");
        q.setOperatorName("admin");
        q.setStatus(1);

        PageResult<AuditLogRecordVO> result = service.page(q);
        assertEquals(1L, result.getTotal());
        assertEquals(100, result.getPageSize());
        assertEquals(1, result.getRecords().size());

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).query(sqlCaptor.capture(), any(RowMapper.class), any(Object[].class));
        assertTrue(sqlCaptor.getValue().contains("datahub.dwd_admin_audit_log"));
        assertTrue(sqlCaptor.getValue().contains("risk_level = ?"));
        assertTrue(sqlCaptor.getValue().contains("trace_id = ?"));
    }

    @Test
    @DisplayName("非法 riskLevel 抛出 400 BusinessException（防枚举注入）")
    void invalidRiskLevelThrowsBadRequest() {
        AuditLogPageQuery q = new AuditLogPageQuery();
        q.setRiskLevel("CRITICAL; DROP TABLE x");
        assertThrows(BusinessException.class, () -> service.page(q));
    }

    @Test
    @DisplayName("详情查询未找到记录时抛出 404")
    @SuppressWarnings("unchecked")
    void detailNotFoundThrows404() {
        when(dorisJdbcClient.getJdbcTemplate()).thenReturn(jdbcTemplate);
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), eq(999L))).thenReturn(List.of());
        BusinessException ex = assertThrows(BusinessException.class, () -> service.getDetailById(999L));
        assertEquals(404, ex.getCode());
    }

    @Test
    @DisplayName("getDatasetMeta 返回语义字段、枚举与留存天数 >= 180")
    void datasetMetaIncludesRetentionAndEnums() {
        when(dataIntelligenceService.getFieldMetas(AuditLogDatasetServiceImpl.AUDIT_DATASET_ID)).thenReturn(List.of());
        Map<String, Object> meta = service.getDatasetMeta();
        assertEquals(AuditLogDatasetServiceImpl.AUDIT_DATASET_ID, meta.get("datasetId"));
        assertTrue((Integer) meta.get("retentionDays") >= 180);
    }
}
