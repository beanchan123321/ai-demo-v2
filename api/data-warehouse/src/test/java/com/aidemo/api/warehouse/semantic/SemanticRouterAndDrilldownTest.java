package com.aidemo.api.warehouse.semantic;

import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.provider.ProviderFactory;
import com.aidemo.api.warehouse.semantic.askdata.drilldown.SemanticDrilldownService;
import com.aidemo.api.warehouse.semantic.askdata.guardrail.SemanticGuardrailService;
import com.aidemo.api.warehouse.semantic.askdata.router.SemanticAskDataRouter;
import com.aidemo.api.warehouse.semantic.compiler.MqlQuery;
import com.aidemo.api.warehouse.semantic.compiler.MqlValidator;
import com.aidemo.api.warehouse.semantic.compiler.SemanticQueryCompiler;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemDimension;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemMetric;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemModel;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemDimensionMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemGoldenQaMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemMetricMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemModelMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemRelationMapper;
import com.aidemo.api.warehouse.semantic.metadata.service.SemanticApprovalStatus;
import com.aidemo.api.warehouse.semantic.sync.SemanticRetrievalClient;
import com.aidemo.api.warehouse.service.DatasetService;
import com.aidemo.api.warehouse.service.SqlParamInjector;
import com.aidemo.api.warehouse.service.impl.AiDataQueryServiceImpl;
import com.aidemo.api.warehouse.util.BiSqlValidator;
import com.aidemo.api.warehouse.vo.QueryRequest;
import com.aidemo.api.warehouse.vo.QueryResponse;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SemanticRouterAndDrilldownTest {

    @Mock
    private SemanticRetrievalClient retrievalClient;
    @Mock
    private SemGoldenQaMapper goldenQaMapper;
    @Mock
    private SemModelMapper modelMapper;
    @Mock
    private SemMetricMapper metricMapper;
    @Mock
    private SemDimensionMapper dimensionMapper;
    @Mock
    private SemRelationMapper relationMapper;
    @Mock
    private DwDatasetTableMapper datasetTableMapper;
    @Mock
    private DatasetService datasetService;
    @Mock
    private SemanticGuardrailService guardrailService;

    @Test
    void featureFlagOffShouldBypassSemanticRouterCompletely() {
        SemanticAskDataRouter router = mock(SemanticAskDataRouter.class);
        when(router.isSemanticEnabled()).thenReturn(false);

        AiDataQueryServiceImpl service = new AiDataQueryServiceImpl(
                datasetTableMapper, mock(DwDatasourceMapper.class), mock(DwDatasetFieldMapper.class),
                mock(ProviderFactory.class), new BiSqlValidator(), new ObjectMapper(), null);
        service.setSemanticAskDataRouter(router);

        QueryRequest req = new QueryRequest();
        req.setQuestion("上月高风险审计次数是多少");
        // datasetId is null -> falls through to original Dataset validation ("datasetId 不能为空")
        assertThrows(BusinessException.class, () -> service.query(req));
        verify(router, never()).tryRouteSemantic(anyString(), any(), any());
    }

    @Test
    void routerShouldReturnSemanticResponseWithDrilldownAndOntologyBindings() {
        MqlValidator validator = new MqlValidator(
                modelMapper, metricMapper, dimensionMapper, relationMapper, datasetTableMapper, new ObjectMapper());
        SemanticQueryCompiler compiler = new SemanticQueryCompiler(new BiSqlValidator());
        SemanticAskDataRouter router = new SemanticAskDataRouter(
                retrievalClient, goldenQaMapper, validator, compiler, guardrailService, new ObjectMapper());
        ReflectionTestUtils.setField(router, "semanticEnabled", true);

        ChatClient chatClient = mock(ChatClient.class, RETURNS_DEEP_STUBS);
        ReflectionTestUtils.setField(router, "chatClient", chatClient);

        when(retrievalClient.search(anyString(), eq(List.of("METRIC")), anyInt())).thenReturn(List.of(
                new SemanticRetrievalClient.SemanticHit("METRIC:1", "METRIC", "high_risk_cnt", 10L, "高风险次数", 0.9, "RRF")));
        when(retrievalClient.search(anyString(), eq(List.of("DIMENSION")), anyInt())).thenReturn(List.of(
                new SemanticRetrievalClient.SemanticHit("DIMENSION:101", "DIMENSION", "dept_id", 10L, "部门", 0.8, "RRF")));
        when(goldenQaMapper.selectList("SEMANTIC", "ACTIVE", null)).thenReturn(List.of());

        String mqlJson = "{\"version\":\"1.0\",\"metrics\":[{\"code\":\"high_risk_cnt\"}],\"dimensions\":[{\"code\":\"dept_id\"}]}";
        when(chatClient.prompt().system(anyString()).user(anyString()).call().content()).thenReturn(mqlJson);

        SemModel model = new SemModel();
        model.setId(10L);
        model.setCode("audit_model");
        model.setDatasetId(1001L);
        model.setPrimaryKeyCol("id");
        model.setApprovalStatus(SemanticApprovalStatus.PUBLISHED);
        when(modelMapper.selectById(10L)).thenReturn(model);

        DwDatasetTable ds = new DwDatasetTable();
        ds.setId(1001L);
        ds.setDorisTable("ads_ont_audit_log");
        when(datasetTableMapper.selectById(1001L)).thenReturn(ds);

        SemMetric metric = new SemMetric();
        metric.setId(1L);
        metric.setCode("high_risk_cnt");
        metric.setName("高风险次数");
        metric.setMetricType("DERIVED");
        metric.setModelId(10L);
        metric.setAggType("COUNT");
        metric.setAggExpr("id");
        metric.setFilterExpr("risk_level = 3");
        metric.setUnit("次");
        metric.setFormulaDesc("risk_level=3 的审计次数");
        metric.setApprovalStatus(SemanticApprovalStatus.PUBLISHED);
        when(metricMapper.selectByCode("high_risk_cnt")).thenReturn(metric);

        SemDimension dim = new SemDimension();
        dim.setId(101L);
        dim.setModelId(10L);
        dim.setCode("dept_id");
        dim.setName("部门");
        dim.setExpr("dept_id");
        dim.setDataType("BIGINT");
        dim.setOntologyObjectCode("SysDepartment");
        dim.setStatus("ACTIVE");
        when(dimensionMapper.selectList(10L, null, "ACTIVE")).thenReturn(List.of(dim));
        when(relationMapper.selectList(null, "ACTIVE")).thenReturn(List.of());

        when(guardrailService.executeCompiled(any(), any())).thenReturn(List.of(Map.of("dept_id", 200L, "high_risk_cnt", 5L)));
        when(guardrailService.extractFieldMeta(anyList(), any())).thenReturn(List.of());

        Optional<QueryResponse> respOpt = router.tryRouteSemantic("各部门高风险次数", 88L, "trace-1");
        assertTrue(respOpt.isPresent());
        QueryResponse resp = respOpt.get();
        assertEquals("SEMANTIC", resp.getQuerySource());
        assertNotNull(resp.getAppliedMql());
        assertEquals(1001L, resp.getDrilldownContext().getDatasetId());
        assertEquals("high_risk_cnt", resp.getDrilldownContext().getMetricCode());
        assertEquals("SysDepartment", resp.getOntologyBindings().get(0).getOntologyObjectCode());
    }

    @Test
    void routerShouldFallbackToDatasetWhenMqlRepairFails() {
        MqlValidator validator = new MqlValidator(
                modelMapper, metricMapper, dimensionMapper, relationMapper, datasetTableMapper, new ObjectMapper());
        SemanticQueryCompiler compiler = new SemanticQueryCompiler(new BiSqlValidator());
        SemanticAskDataRouter router = new SemanticAskDataRouter(
                retrievalClient, goldenQaMapper, validator, compiler, guardrailService, new ObjectMapper());
        ReflectionTestUtils.setField(router, "semanticEnabled", true);

        ChatClient chatClient = mock(ChatClient.class, RETURNS_DEEP_STUBS);
        ReflectionTestUtils.setField(router, "chatClient", chatClient);

        when(retrievalClient.search(anyString(), eq(List.of("METRIC")), anyInt())).thenReturn(List.of(
                new SemanticRetrievalClient.SemanticHit("METRIC:1", "METRIC", "high_risk_cnt", 10L, "高风险次数", 0.9, "RRF")));
        when(retrievalClient.search(anyString(), eq(List.of("DIMENSION")), anyInt())).thenReturn(List.of());
        when(goldenQaMapper.selectList("SEMANTIC", "ACTIVE", null)).thenReturn(List.of());

        // Both initial & repaired MQL refer to non-existent metric -> graceful fallback to empty (Dataset path)
        when(chatClient.prompt().system(anyString()).user(anyString()).call().content())
                .thenReturn("{\"version\":\"1.0\",\"metrics\":[{\"code\":\"unknown_metric\"}]}");

        Optional<QueryResponse> respOpt = router.tryRouteSemantic("随便问个不存在的指标", 88L, "trace-2");
        assertTrue(respOpt.isEmpty());
    }

    @Test
    void drilldownShouldPreserveMetricFilterAndRls() {
        SemanticDrilldownService service = new SemanticDrilldownService(
                metricMapper, modelMapper, dimensionMapper, datasetTableMapper,
                datasetService, guardrailService, new ObjectMapper());

        SemMetric metric = new SemMetric();
        metric.setId(1L);
        metric.setCode("high_risk_cnt");
        metric.setModelId(10L);
        metric.setFilterExpr("risk_level = 3");
        metric.setDrilldownColumnsJson("[\"id\",\"operator_name\",\"risk_level\",\"dept_id\"]");
        metric.setApprovalStatus(SemanticApprovalStatus.PUBLISHED);
        when(metricMapper.selectByCode("high_risk_cnt")).thenReturn(metric);

        SemModel model = new SemModel();
        model.setId(10L);
        model.setDatasetId(1001L);
        model.setDefaultFilterSql("is_deleted = 0");
        model.setApprovalStatus(SemanticApprovalStatus.PUBLISHED);
        when(modelMapper.selectById(10L)).thenReturn(model);

        DwDatasetTable ds = new DwDatasetTable();
        ds.setId(1001L);
        ds.setDorisTable("ads_ont_audit_log");
        when(datasetTableMapper.selectById(1001L)).thenReturn(ds);

        SemDimension deptDim = new SemDimension();
        deptDim.setId(101L);
        deptDim.setModelId(10L);
        deptDim.setCode("dept_id");
        deptDim.setExpr("dept_id");
        deptDim.setRlsPolicyKey("CURRENT_DEPT_AND_CHILDREN");
        when(dimensionMapper.selectList(10L, null, "ACTIVE")).thenReturn(List.of(deptDim));

        when(guardrailService.loadUserContext(88L))
                .thenReturn(new SqlParamInjector.UserContext(88L, "bean", "Bean", 10L, List.of("10", "11")));
        when(guardrailService.executeParameterized(anyString(), anyList(), anyString(), any(), any()))
                .thenReturn(List.of(Map.of("id", 1L, "operator_name", "alice")));

        SemanticDrilldownService.DrilldownRequest req = new SemanticDrilldownService.DrilldownRequest();
        req.setMetricCode("high_risk_cnt");
        req.setUserId(88L);
        req.setPageNum(1);
        req.setPageSize(20);

        QueryResponse resp = service.drilldown(req);
        assertEquals("DATASET", resp.getQuerySource());

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<List<Object>> paramsCaptor = ArgumentCaptor.forClass(List.class);
        verify(guardrailService).executeParameterized(sqlCaptor.capture(), paramsCaptor.capture(), anyString(), any(), any());

        String sql = sqlCaptor.getValue();
        assertTrue(sql.contains("(is_deleted = 0)"));
        assertTrue(sql.contains("(risk_level = 3)"));
        assertTrue(sql.contains("`dept_id` IN (?, ?)"));
        assertTrue(sql.contains("LIMIT 21 OFFSET 0"));
        assertEquals(List.of("10", "11"), paramsCaptor.getValue());
    }
}
