package com.aidemo.api.warehouse.controller;

import com.aidemo.api.warehouse.entity.DwDatasetFieldMeta;
import com.aidemo.api.warehouse.service.AiDataQueryService;
import com.aidemo.api.warehouse.service.DataIntelligenceService;
import com.aidemo.api.warehouse.service.DatasetService;
import com.aidemo.api.warehouse.vo.DatasetFieldVO;
import com.aidemo.api.warehouse.vo.QueryRequest;
import com.aidemo.api.warehouse.vo.QueryResponse;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InternalOntologyControllerTest {

    private DatasetService datasetService;
    private DataIntelligenceService dataIntelligenceService;
    private AiDataQueryService aiDataQueryService;
    private InternalOntologyController controller;

    @BeforeEach
    void setUp() {
        datasetService = mock(DatasetService.class);
        dataIntelligenceService = mock(DataIntelligenceService.class);
        aiDataQueryService = mock(AiDataQueryService.class);
        controller = new InternalOntologyController(datasetService, dataIntelligenceService, aiDataQueryService);
    }

    @Test
    @DisplayName("table-columns 合并字段定义与 AI 扩展元数据")
    void tableColumnsMergesFieldsAndMetas() {
        DatasetFieldVO f1 = new DatasetFieldVO();
        f1.setOriginName("id");
        f1.setName("id");
        f1.setType("bigint");
        f1.setIsPrimary(1);

        DatasetFieldVO f2 = new DatasetFieldVO();
        f2.setOriginName("status");
        f2.setName("status");
        f2.setType("int");
        f2.setIsPrimary(0);

        DwDatasetFieldMeta meta = new DwDatasetFieldMeta();
        meta.setFieldName("status");
        meta.setDisplayName("状态");
        meta.setEnumValues("{\"0\":\"停用\",\"1\":\"启用\"}");
        meta.setDescription("账号启用状态");
        meta.setIsSensitive(0);

        when(datasetService.getFields(101L)).thenReturn(List.of(f1, f2));
        when(dataIntelligenceService.getFieldMetas(101L)).thenReturn(List.of(meta));

        Result<List<Map<String, Object>>> res = controller.tableColumns(Map.of("datasetOrTable", "ds:101"));
        assertTrue(res.isSuccess());
        assertEquals(2, res.getData().size());
        assertEquals(true, res.getData().get(0).get("primaryKey"));
        assertEquals("状态", res.getData().get(1).get("displayName"));
        assertEquals("{\"0\":\"停用\",\"1\":\"启用\"}", res.getData().get(1).get("enumValues"));
    }

    @Test
    @DisplayName("preview-objects 转换查询条件并委托 AiDataQueryService.query")
    void previewObjectsDelegatesToAiDataQueryService() {
        QueryResponse qr = new QueryResponse();
        qr.setData(List.of(Map.of("id", 1L, "username", "Bean")));
        qr.setTotal(1L);
        when(aiDataQueryService.query(any(QueryRequest.class))).thenReturn(qr);

        Result<Map<String, Object>> res = controller.previewObjects(Map.of(
                "datasetOrTable", "ds:202",
                "displayField", "real_name",
                "keyword", "Bean",
                "filters", Map.of("status", 1),
                "rowScopeFilter", Map.of("field", "dept_id", "deptIds", List.of(10, 20)),
                "pageNum", 2,
                "pageSize", 10
        ));

        assertTrue(res.isSuccess());
        assertEquals(1L, res.getData().get("total"));

        ArgumentCaptor<QueryRequest> captor = ArgumentCaptor.forClass(QueryRequest.class);
        verify(aiDataQueryService).query(captor.capture());
        QueryRequest captured = captor.getValue();
        assertEquals(202L, captured.getDatasetId());
        assertEquals(10, captured.getOffset());
        assertEquals(10, captured.getLimit());
        assertEquals(3, captured.getFilters().size());
    }

    @Test
    @DisplayName("非 ds:<id> 格式被拒绝")
    void rejectsNonDsPrefix() {
        assertThrows(BusinessException.class,
                () -> controller.tableColumns(Map.of("datasetOrTable", "ads_ont_user")));
        assertThrows(BusinessException.class,
                () -> controller.previewObjects(Map.of("datasetOrTable", "ds:abc")));
    }

    @Test
    @DisplayName("RoleGroup 数据集行级过滤自动兼容 dept_id IS NULL 通用记录")
    void previewObjectsRoleGroupUsesInOrNullRowScope() {
        var ds = new com.aidemo.api.warehouse.vo.DatasetTableVO();
        ds.setId(303L);
        ds.setName("角色组主数据（ads_ont_role_group）");
        ds.setInfo("{\"table\":\"ads_ont_role_group\"}");
        when(datasetService.getById(303L)).thenReturn(ds);

        QueryResponse qr = new QueryResponse();
        qr.setData(List.of(Map.of("id", 1L, "group_name", "通用角色组")));
        qr.setTotal(1L);
        when(aiDataQueryService.query(any(QueryRequest.class))).thenReturn(qr);

        Result<Map<String, Object>> res = controller.previewObjects(Map.of(
                "datasetOrTable", "ds:303",
                "rowScopeFilter", Map.of("field", "dept_id", "deptIds", List.of(10L)),
                "pageNum", 1,
                "pageSize", 10
        ));

        assertTrue(res.isSuccess());
        ArgumentCaptor<QueryRequest> captor = ArgumentCaptor.forClass(QueryRequest.class);
        verify(aiDataQueryService).query(captor.capture());
        assertEquals("in_or_null", captor.getValue().getFilters().get(0).getOp());
    }

    @Test
    @DisplayName("previewObjects 支持 groups / metrics / orders / filterSpecs 透传")
    void previewObjectsSupportsGroupByMetricsAndFilterSpecs() {
        QueryResponse qr = new QueryResponse();
        qr.setData(List.of(Map.of("status", "running", "cnt", 29)));
        qr.setTotal(1L);
        when(aiDataQueryService.query(any(QueryRequest.class))).thenReturn(qr);

        Result<Map<String, Object>> res = controller.previewObjects(Map.of(
                "datasetOrTable", "ds:404",
                "filterSpecs", List.of(Map.of("field", "sync_mode", "op", "in", "value", List.of("cdc"))),
                "groups", List.of(Map.of("field", "status")),
                "metrics", List.of(Map.of("function", "COUNT", "alias", "cnt")),
                "orders", List.of(Map.of("field", "cnt", "direction", "desc")),
                "pageNum", 1,
                "pageSize", 20
        ));

        assertTrue(res.isSuccess());
        ArgumentCaptor<QueryRequest> captor = ArgumentCaptor.forClass(QueryRequest.class);
        verify(aiDataQueryService).query(captor.capture());
        QueryRequest q = captor.getValue();
        assertEquals(1, q.getFilters().size());
        assertEquals("in", q.getFilters().get(0).getOp());
        assertEquals("status", q.getGroups().get(0).getField());
        assertEquals("COUNT", q.getMetrics().get(0).getFunction());
        assertEquals("desc", q.getOrders().get(0).getDirection());
    }

    @Test
    @DisplayName("datasetIntelligence 返回数据集摘要、推荐与字段元数据")
    void datasetIntelligenceReturnsDigestRecommendAndMetas() {
        var digest = new com.aidemo.api.warehouse.entity.DwDatasetDigest();
        digest.setSummary("同步任务摘要");
        var rec = new com.aidemo.api.warehouse.entity.DwDatasetRecommend();
        rec.setRecommendedDimensions("[\"status\"]");
        when(dataIntelligenceService.getDigest(404L)).thenReturn(digest);
        when(dataIntelligenceService.getRecommend(404L)).thenReturn(rec);
        when(dataIntelligenceService.getFieldMetas(404L)).thenReturn(List.of());

        Result<Map<String, Object>> res = controller.datasetIntelligence(Map.of("datasetOrTable", "ds:404"));
        assertTrue(res.isSuccess());
        assertEquals(404L, res.getData().get("datasetId"));
        assertEquals(digest, res.getData().get("digest"));
        assertEquals(rec, res.getData().get("recommend"));
    }
}
