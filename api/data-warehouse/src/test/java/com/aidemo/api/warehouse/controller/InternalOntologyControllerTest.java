package com.aidemo.api.warehouse.controller;

import com.aidemo.api.warehouse.entity.DwDatasetFieldMeta;
import com.aidemo.api.warehouse.service.AiDataQueryService;
import com.aidemo.api.warehouse.service.DataIntelligenceService;
import com.aidemo.api.warehouse.service.DatasetGroupService;
import com.aidemo.api.warehouse.service.DatasetService;
import com.aidemo.api.warehouse.vo.DatasetFieldVO;
import com.aidemo.api.warehouse.vo.DatasetGroupVO;
import com.aidemo.api.warehouse.vo.DatasetTableVO;
import com.aidemo.api.warehouse.vo.QueryRequest;
import com.aidemo.api.warehouse.vo.QueryResponse;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.PageResult;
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
    private DatasetGroupService datasetGroupService;
    private DataIntelligenceService dataIntelligenceService;
    private AiDataQueryService aiDataQueryService;
    private InternalOntologyController controller;

    @BeforeEach
    void setUp() {
        datasetService = mock(DatasetService.class);
        datasetGroupService = mock(DatasetGroupService.class);
        dataIntelligenceService = mock(DataIntelligenceService.class);
        aiDataQueryService = mock(AiDataQueryService.class);
        controller = new InternalOntologyController(datasetService, datasetGroupService,
                dataIntelligenceService, aiDataQueryService);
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

    @Test
    @DisplayName("dataset-catalog 单数据集返回摘要/推荐/字段语义合并结果")
    void datasetCatalogMergesDigestRecommendAndFieldSemantics() {
        DatasetTableVO ds = new DatasetTableVO();
        ds.setId(386149559488741376L);
        ds.setName("异常日志（ads_ont_exception_log）");
        ds.setGroupId(386149548822626304L);
        ds.setType("db");
        // 生产数据 doris_table 为 NULL，物理表名在 info.table
        ds.setInfo("{\"table\":\"ads_ont_exception_log\"}");
        when(datasetService.getById(386149559488741376L)).thenReturn(ds);

        DatasetGroupVO group = new DatasetGroupVO();
        group.setId(386149548822626304L);
        group.setName("日志与审计");
        when(datasetGroupService.tree()).thenReturn(List.of(group));

        var digest = new com.aidemo.api.warehouse.entity.DwDatasetDigest();
        digest.setSummary("系统异常日志明细");
        digest.setDataDomain("运维监控");
        when(dataIntelligenceService.getDigest(386149559488741376L)).thenReturn(digest);
        var rec = new com.aidemo.api.warehouse.entity.DwDatasetRecommend();
        rec.setRecommendedTimeField("create_time");
        rec.setRecommendedDimensions("[\"module\",\"exception_type\"]");
        rec.setRecommendedMetrics("[\"COUNT\"]");
        when(dataIntelligenceService.getRecommend(386149559488741376L)).thenReturn(rec);

        DatasetFieldVO timeField = new DatasetFieldVO();
        timeField.setOriginName("create_time");
        timeField.setName("create_time");
        timeField.setType("datetime");
        timeField.setGroupType("d");
        DatasetFieldVO typeField = new DatasetFieldVO();
        typeField.setOriginName("exception_type");
        typeField.setName("exception_type");
        typeField.setType("text");
        typeField.setGroupType("q");
        when(datasetService.getFields(386149559488741376L)).thenReturn(List.of(timeField, typeField));

        DwDatasetFieldMeta meta = new DwDatasetFieldMeta();
        meta.setFieldName("exception_type");
        meta.setDisplayName("异常类型");
        meta.setDescription("Java 异常类名或错误分类");
        meta.setEnumValues("{\"NPE\":\"空指针\"}");
        meta.setIsSensitive(0);
        when(dataIntelligenceService.getFieldMetas(386149559488741376L)).thenReturn(List.of(meta));

        Result<Map<String, Object>> res = controller.datasetCatalog(Map.of("datasetId", "386149559488741376"));
        assertTrue(res.isSuccess());
        assertEquals(InternalOntologyController.FIELD_PRIORITY, res.getData().get("fieldPriority"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> datasets = (List<Map<String, Object>>) res.getData().get("datasets");
        assertEquals(1, datasets.size());
        Map<String, Object> card = datasets.get(0);
        assertEquals("ads_ont_exception_log", card.get("physicalTable"));
        assertEquals("日志与审计", card.get("groupName"));
        assertEquals("系统异常日志明细", card.get("summary"));
        assertEquals("create_time", card.get("recommendedTimeField"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> fields = (List<Map<String, Object>>) card.get("fields");
        assertEquals(2, fields.size());
        // 无 AI 语义时回退原始列名
        assertEquals("create_time", fields.get(0).get("displayName"));
        // datetime 列语义是时间轴，不能因为 group_type=d 就被当成普通维度
        assertEquals("TIME", fields.get(0).get("semanticType"));
        // AI 语义优先于原始列名
        assertEquals("异常类型", fields.get(1).get("displayName"));
        assertEquals("Java 异常类名或错误分类", fields.get(1).get("description"));
        assertEquals("{\"NPE\":\"空指针\"}", fields.get(1).get("enumValues"));
        // text 列即使被上游标成量化(q)，也不可能是指标
        assertEquals("DIMENSION", fields.get(1).get("semanticType"));
    }

    @Test
    @DisplayName("dataset-catalog 列举模式支持分页且 includeFields=false 不返回字段")
    void datasetCatalogListsPagedDatasetsWithoutFields() {
        DatasetTableVO ds = new DatasetTableVO();
        ds.setId(500L);
        ds.setName("操作日志（ads_ont_operation_log）");
        ds.setInfo("{\"table\":\"ads_ont_operation_log\"}");
        when(datasetService.page(null, null, 1, 50)).thenReturn(PageResult.of(List.of(ds), 21L, 1, 50));
        when(datasetGroupService.tree()).thenReturn(List.of());

        Result<Map<String, Object>> res = controller.datasetCatalog(Map.of(
                "pageNum", 1, "pageSize", 50, "includeFields", false));
        assertTrue(res.isSuccess());
        assertEquals(21L, res.getData().get("total"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> datasets = (List<Map<String, Object>>) res.getData().get("datasets");
        assertEquals(1, datasets.size());
        assertEquals("ads_ont_operation_log", datasets.get(0).get("physicalTable"));
        assertTrue(!datasets.get(0).containsKey("fields"));
    }

    @Test
    @DisplayName("dataset-catalog 非法 datasetId 被拒绝")
    void datasetCatalogRejectsIllegalDatasetId() {
        assertThrows(BusinessException.class, () -> controller.datasetCatalog(Map.of("datasetOrTable", "ds:abc")));
        assertThrows(BusinessException.class, () -> controller.datasetCatalog(Map.of("datasetId", "0")));
    }

    @Test
    @DisplayName("resolvePhysicalTable 优先 dorisTable，其次 info.table，最后名称括号")
    void resolvePhysicalTablePrefersConfiguredValue() {
        DatasetTableVO withDoris = new DatasetTableVO();
        withDoris.setDorisTable("dwd_override");
        withDoris.setInfo("{\"table\":\"ads_ignored\"}");
        assertEquals("dwd_override", InternalOntologyController.resolvePhysicalTable(withDoris));

        DatasetTableVO withInfo = new DatasetTableVO();
        withInfo.setInfo("{\"table\":\"ads_ont_access_log\"}");
        assertEquals("ads_ont_access_log", InternalOntologyController.resolvePhysicalTable(withInfo));

        DatasetTableVO withName = new DatasetTableVO();
        withName.setName("访问审计日志（ads_ont_access_log）");
        assertEquals("ads_ont_access_log", InternalOntologyController.resolvePhysicalTable(withName));

        DatasetTableVO empty = new DatasetTableVO();
        empty.setName("无物理表名称");
        assertEquals(null, InternalOntologyController.resolvePhysicalTable(empty));
    }

    @Test
    @DisplayName("resolveSemanticType 按物理类型与列名语义判定 TIME/METRIC/DIMENSION")
    void resolveSemanticTypeFollowsPhysicalTypeAndName() {
        // 数值量化列 -> 指标
        assertEquals("METRIC", InternalOntologyController.resolveSemanticType(
                "amount", field("decimal(18,2)", "q", 0), null));
        // text 列即使被上游标成量化，也只能是维度
        assertEquals("DIMENSION", InternalOntologyController.resolveSemanticType(
                "exception_type", field("text", "q", 0), null));
        // 主键/标识列不是指标
        assertEquals("DIMENSION", InternalOntologyController.resolveSemanticType(
                "user_id", field("bigint", "q", 1), null));
        // 时间列优先识别为 TIME
        assertEquals("TIME", InternalOntologyController.resolveSemanticType(
                "create_time", field("datetime", "d", 0), null));
        // 名称像时间、但语义是耗时的列 -> 指标
        assertEquals("METRIC", InternalOntologyController.resolveSemanticType(
                "duration_time", field("bigint", "q", 0), null));
        // 中文显示名为“耗时”的列同样不算时间轴
        DwDatasetFieldMeta latency = new DwDatasetFieldMeta();
        latency.setDisplayName("耗时");
        assertEquals("METRIC", InternalOntologyController.resolveSemanticType(
                "exec_ms", field("int", "q", 0), latency));
    }

    @Test
    @DisplayName("dataset-catalog 语义角色：声明优先，未声明回退推断并标注来源")
    void datasetCatalogPrefersDeclaredSemanticRole() {
        DatasetTableVO ds = new DatasetTableVO();
        ds.setId(606L);
        ds.setName("访问审计日志");
        when(datasetService.getById(606L)).thenReturn(ds);

        DatasetFieldVO uri = new DatasetFieldVO();
        uri.setOriginName("access_uri");
        uri.setName("access_uri");
        uri.setType("text");
        uri.setGroupType("d");
        uri.setIsPrimary(0);

        DatasetFieldVO name = new DatasetFieldVO();
        name.setOriginName("username");
        name.setName("username");
        name.setType("text");
        name.setGroupType("d");
        name.setIsPrimary(0);

        DatasetFieldVO flag = new DatasetFieldVO();
        flag.setOriginName("success");
        flag.setName("success");
        flag.setType("text");
        flag.setGroupType("d");
        flag.setIsPrimary(0);

        DwDatasetFieldMeta uriMeta = new DwDatasetFieldMeta();
        uriMeta.setFieldName("access_uri");
        uriMeta.setSemanticRole("URI");

        DwDatasetFieldMeta flagMeta = new DwDatasetFieldMeta();
        flagMeta.setFieldName("success");
        flagMeta.setEnumValues("{\"1\":\"成功\",\"0\":\"失败\"}");

        when(datasetService.getFields(606L)).thenReturn(List.of(uri, name, flag));
        when(dataIntelligenceService.getFieldMetas(606L)).thenReturn(List.of(uriMeta, flagMeta));

        Result<Map<String, Object>> res = controller.datasetCatalog(Map.of("datasetOrTable", "ds:606"));
        assertTrue(res.isSuccess());

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> fields = (List<Map<String, Object>>) ((List<Map<String, Object>>)
                res.getData().get("datasets")).get(0).get("fields");
        assertEquals(3, fields.size());
        // 声明值优先
        assertEquals("URI", fields.get(0).get("semanticRole"));
        assertEquals("DECLARED", fields.get(0).get("roleSource"));
        // 未声明 -> 推断为维度
        assertEquals("DIMENSION", fields.get(1).get("semanticRole"));
        assertEquals("INFERRED", fields.get(1).get("roleSource"));
        // 有枚举值 -> 推断为 ENUM
        assertEquals("ENUM", fields.get(2).get("semanticRole"));
        assertEquals("INFERRED", fields.get(2).get("roleSource"));
    }

    @Test
    @DisplayName("非法声明值按未声明处理，不打断 catalog")
    void invalidDeclaredRoleFallsBackToInference() {
        DwDatasetFieldMeta meta = new DwDatasetFieldMeta();
        meta.setSemanticRole("NOT_A_ROLE");
        assertEquals("INFERRED", InternalOntologyController.resolveRoleSource(meta));
        assertEquals("TIME", InternalOntologyController.resolveSemanticRole(
                "create_time", field("datetime", "d", 0), meta));
    }

    private static DatasetFieldVO field(String type, String groupType, Integer primary) {
        DatasetFieldVO f = new DatasetFieldVO();
        f.setType(type);
        f.setGroupType(groupType);
        f.setIsPrimary(primary);
        return f;
    }
}
