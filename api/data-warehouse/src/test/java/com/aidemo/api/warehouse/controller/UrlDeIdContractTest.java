//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB URL去ID
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S1068：移除未使用的 objectMapper 字段
package com.aidemo.api.warehouse.controller;

import com.aidemo.api.warehouse.mapper.DwMaterializedTableMapper;
import com.aidemo.api.warehouse.provider.ApiProvider;
import com.aidemo.api.warehouse.service.AiDataQueryService;
import com.aidemo.api.warehouse.service.ChartDataService;
import com.aidemo.api.warehouse.service.DataIntelligenceService;
import com.aidemo.api.warehouse.service.DatasetService;
import com.aidemo.api.warehouse.service.DatasourceService;
import com.aidemo.api.warehouse.service.DorisSchemaService;
import com.aidemo.api.warehouse.service.PublishedApiService;
import com.aidemo.api.warehouse.service.SeaTunnelJobService;
import com.aidemo.api.warehouse.service.SqlParamInjector;
import com.aidemo.api.warehouse.service.SyncTaskService;
import com.aidemo.api.warehouse.service.impl.ApiSourceRefreshScheduler;
import com.aidemo.api.warehouse.service.impl.AiConfigGenerationServiceImpl;
import com.aidemo.api.warehouse.service.impl.ExcelImportService;
import com.aidemo.api.warehouse.service.impl.MaterializedTableRefreshService;
import com.aidemo.api.warehouse.provider.FieldInfo;
import com.aidemo.api.warehouse.vo.DatasetTableVO;
import com.aidemo.api.warehouse.vo.SyncTaskVO;
import com.aidemo.common.handler.GlobalExceptionHandler;
import com.aidemo.common.util.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.stream.Stream;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * data-warehouse「URL 去 ID」契约回归（契约 .deploy26/CONTRACT-URL-DEID.md，Wave A）：
 * <ul>
 *   <li>全部 21 个含 ID 类参数的 GET 端点已翻转为 POST + JSON body——旧 GET 一律不再映射（404）；</li>
 *   <li>旧 GET /datasource/validate 与既有 POST /validate 冲突，翻转端点改子路径 /validate/saved；</li>
 *   <li>新 POST 端点 body 绑定字段名与原 query 参数一致；Service 层调用不变；</li>
 *   <li>chart/user-context 的「userId 必须等于当前登录用户」强校验保留。</li>
 * </ul>
 * 覆盖的被翻转端点（api_path 均为裸路径条目，方法无关，零种子改动）：
 * dataset/list|detail|listByGroup|refs|fields、datasource/base|detail|validate(saved)|tables|tableFields、
 * materialized/config/detail、sync/detail|status|restart-all-cdc/status、chart/user-context、
 * seatunnel/jobs/detail、publish-api/by-dataset、ai/datasets/fields|digest|schema|recommend。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("data-warehouse URL去ID 契约：GET→POST 翻转与旧 GET 删除")
class UrlDeIdContractTest {

    @Mock private DatasetService datasetService;
    @Mock private DorisSchemaService dorisSchemaService;
    @Mock private DatasourceService datasourceService;
    @Mock private ApiProvider apiProvider;
    @Mock private ExcelImportService excelImportService;
    @Mock private ApiSourceRefreshScheduler apiSourceRefreshScheduler;
    @Mock private MaterializedTableRefreshService refreshService;
    @Mock private DwMaterializedTableMapper matTableMapper;
    @Mock private SyncTaskService syncTaskService;
    @Mock private ChartDataService chartDataService;
    @Mock private SqlParamInjector sqlParamInjector;
    @Mock private JwtService jwtService;
    @Mock private SeaTunnelJobService seaTunnelJobService;
    @Mock private PublishedApiService publishedApiService;
    @Mock private AiDataQueryService aiDataQueryService;
    @Mock private DataIntelligenceService dataIntelligenceService;
    @Mock private AiConfigGenerationServiceImpl aiConfigGenerationService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        DatasetController datasetController = new DatasetController(datasetService, dorisSchemaService);
        DatasourceController datasourceController =
                new DatasourceController(datasourceService, apiProvider, excelImportService, apiSourceRefreshScheduler);
        MaterializedTableController materializedController = new MaterializedTableController(refreshService, matTableMapper);
        SyncTaskController syncController = new SyncTaskController(syncTaskService);
        ChartDataController chartDataController = new ChartDataController(chartDataService, sqlParamInjector, jwtService);
        SeaTunnelJobController seatunnelController = new SeaTunnelJobController(seaTunnelJobService);
        PublishedApiController publishedController = new PublishedApiController(publishedApiService);
        AiDataQueryController aiController = new AiDataQueryController(
                datasetService, aiDataQueryService, dataIntelligenceService, aiConfigGenerationService);
        mockMvc = MockMvcBuilders.standaloneSetup(
                        datasetController, datasourceController, materializedController, syncController,
                        chartDataController, seatunnelController, publishedController, aiController)
                .setControllerAdvice(new GlobalExceptionHandler(null, new ObjectMapper()))
                .build();
    }

    /** 全部被翻转端点的旧 GET 形态：一律应 404（方法不支持/无映射），不留兼容双路径 */
    static Stream<String> flippedLegacyGetUrls() {
        return Stream.of(
                "/api/warehouse/dataset/list?groupId=1&keyword=&pageNum=1&pageSize=10",
                "/api/warehouse/dataset/detail?id=1",
                "/api/warehouse/dataset/listByGroup?groupId=1",
                "/api/warehouse/dataset/refs?id=1",
                "/api/warehouse/dataset/fields?tableId=1",
                "/api/warehouse/datasource/base?id=1",
                "/api/warehouse/datasource/detail?id=1",
                "/api/warehouse/datasource/validate?id=1",
                "/api/warehouse/datasource/tables?id=1",
                "/api/warehouse/datasource/tableFields?id=1&tableName=dw_order",
                "/api/warehouse/materialized/config/detail?id=1",
                "/api/warehouse/sync/detail?id=1",
                "/api/warehouse/sync/status?id=1",
                "/api/warehouse/sync/restart-all-cdc/status?batchId=batch-1",
                "/api/warehouse/chart/user-context?userId=1",
                "/api/warehouse/seatunnel/jobs/detail?jobId=job-1",
                "/api/warehouse/publish-api/by-dataset?datasetId=1",
                "/api/warehouse/ai/datasets/fields?id=1",
                "/api/warehouse/ai/digest?datasetId=1",
                "/api/warehouse/ai/schema?datasetId=1",
                "/api/warehouse/ai/recommend?datasetId=1");
    }

    @ParameterizedTest(name = "[{index}] 旧 GET 已删除：{0}")
    @DisplayName("全部被翻转端点：旧 GET 一律 404（方法不支持），ID 不再出现在 URL")
    @MethodSource("flippedLegacyGetUrls")
    void legacyGetShouldBeGone(String url) throws Exception {
        mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));
    }

    @Test
    @DisplayName("POST /dataset/list：body {groupId,keyword,pageNum,pageSize}，字段名与原 query 一致")
    void datasetListByPostBody() throws Exception {
        when(datasetService.page(9L, "订单", 2, 50)).thenReturn(
                com.aidemo.common.result.PageResult.of(List.of(new DatasetTableVO()), 1L, 2, 50));
        mockMvc.perform(post("/api/warehouse/dataset/list")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"groupId\":9,\"keyword\":\"订单\",\"pageNum\":2,\"pageSize\":50}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(datasetService).page(9L, "订单", 2, 50);
    }

    @Test
    @DisplayName("POST /dataset/detail：body {id} 命中详情，Service 调用不变")
    void datasetDetailByPostBody() throws Exception {
        when(datasetService.getById(1L)).thenReturn(new DatasetTableVO());
        mockMvc.perform(post("/api/warehouse/dataset/detail")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(datasetService).getById(1L);
    }

    @Test
    @DisplayName("POST /dataset/detail：body 缺 id → 400（@NotNull 生效）")
    void datasetDetailMissingIdShould400() throws Exception {
        mockMvc.perform(post("/api/warehouse/dataset/detail")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400));
        verify(datasetService, never()).getById(any());
    }

    @Test
    @DisplayName("POST /datasource/tableFields：body {id,tableName} 双参数绑定")
    void datasourceTableFieldsByPostBody() throws Exception {
        when(datasourceService.getTableFields(3L, "dw_order")).thenReturn(List.of(new FieldInfo()));
        mockMvc.perform(post("/api/warehouse/datasource/tableFields")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":3,\"tableName\":\"dw_order\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(datasourceService).getTableFields(3L, "dw_order");
    }

    @Test
    @DisplayName("POST /datasource/validate/saved：冲突改径后的新端点可用；旧 GET /validate 不再映射")
    void datasourceValidateSavedByPostBody() throws Exception {
        when(datasourceService.validateById(5L)).thenReturn(new com.aidemo.api.warehouse.provider.CheckResult());
        mockMvc.perform(post("/api/warehouse/datasource/validate/saved")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(datasourceService).validateById(5L);
    }

    @Test
    @DisplayName("POST /sync/restart-all-cdc/status：body {batchId}（String 类 ID 参数同样迁移）")
    void cdcRestartStatusByPostBody() throws Exception {
        when(syncTaskService.getCdcRestartBatch("batch-1")).thenReturn(new com.aidemo.api.warehouse.vo.CdcRestartBatchVO());
        mockMvc.perform(post("/api/warehouse/sync/restart-all-cdc/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"batchId\":\"batch-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(syncTaskService).getCdcRestartBatch("batch-1");
    }

    @Test
    @DisplayName("POST /sync/status：body {id} 查实时状态")
    void syncStatusByPostBody() throws Exception {
        when(syncTaskService.getById(7L)).thenReturn(new SyncTaskVO());
        mockMvc.perform(post("/api/warehouse/sync/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":7}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(syncTaskService).getById(7L);
    }

    @Test
    @DisplayName("POST /chart/user-context：body userId 与 token 用户一致 → 200（强校验保留，来源改 body）")
    void userContextByPostBodyAllowed() throws Exception {
        Claims claims = org.mockito.Mockito.mock(Claims.class);
        when(jwtService.validateToken("tok")).thenReturn(claims);
        when(jwtService.getUserId(claims)).thenReturn(42L);
        when(sqlParamInjector.loadUser(42L)).thenReturn(new SqlParamInjector.UserContext(
                42L, "u42", "用户42", 2L, List.of("2")));
        mockMvc.perform(post("/api/warehouse/chart/user-context")
                        .header("Authorization", "Bearer tok")
                        .header("X-User-Id", "42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":42}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(sqlParamInjector).loadUser(42L);
    }

    @Test
    @DisplayName("POST /chart/user-context：body userId != token 用户 → 403（强校验不变，无法越权读他人上下文）")
    void userContextByPostBodyForbiddenOnMismatch() throws Exception {
        Claims claims = org.mockito.Mockito.mock(Claims.class);
        when(jwtService.validateToken("tok")).thenReturn(claims);
        when(jwtService.getUserId(claims)).thenReturn(1L);
        mockMvc.perform(post("/api/warehouse/chart/user-context")
                        .header("Authorization", "Bearer tok")
                        .header("X-User-Id", "1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(403));
        verify(sqlParamInjector, never()).loadUser(any());
    }

    @Test
    @DisplayName("POST /seatunnel/jobs/detail：body {jobId}（既有 SeaTunnelJobIdSo 复用）")
    void seatunnelJobDetailByPostBody() throws Exception {
        when(seaTunnelJobService.getByJobId("st-job-1")).thenReturn(new com.aidemo.api.warehouse.vo.SeaTunnelJobVO());
        mockMvc.perform(post("/api/warehouse/seatunnel/jobs/detail")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jobId\":\"st-job-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(seaTunnelJobService).getByJobId("st-job-1");
    }

    @Test
    @DisplayName("POST /seatunnel/jobs/restart：body {jobId}（2026-11-17 新增重启链路契约）")
    void seatunnelJobRestartByPostBody() throws Exception {
        mockMvc.perform(post("/api/warehouse/seatunnel/jobs/restart")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jobId\":\"st-job-9\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(seaTunnelJobService).restartJob("st-job-9");
    }

    @Test
    @DisplayName("POST /publish-api/by-dataset：body {datasetId}")
    void publishApiByDatasetByPostBody() throws Exception {
        when(publishedApiService.getByDataset(8L)).thenReturn(new com.aidemo.api.warehouse.entity.DwPublishedApi());
        mockMvc.perform(post("/api/warehouse/publish-api/by-dataset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"datasetId\":8}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(publishedApiService).getByDataset(8L);
    }

    @Test
    @DisplayName("POST /ai/digest|schema|recommend：body {datasetId} 三端点统一绑定 DatasetIdSo")
    void aiMetaByPostBody() throws Exception {
        when(dataIntelligenceService.getDigest(6L)).thenReturn(new com.aidemo.api.warehouse.entity.DwDatasetDigest());
        when(dataIntelligenceService.getFieldMetas(6L)).thenReturn(List.of());
        when(dataIntelligenceService.getRecommend(6L)).thenReturn(new com.aidemo.api.warehouse.entity.DwDatasetRecommend());
        for (String path : List.of("/api/warehouse/ai/digest", "/api/warehouse/ai/schema", "/api/warehouse/ai/recommend")) {
            mockMvc.perform(post(path)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"datasetId\":6}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(200));
        }
        verify(dataIntelligenceService).getDigest(6L);
        verify(dataIntelligenceService).getFieldMetas(6L);
        verify(dataIntelligenceService).getRecommend(6L);
    }

    @Test
    @DisplayName("豁免端点保持 GET：datasource/types 无参数仍可 GET（契约豁免清单抽查）")
    void exemptEndpointStaysGet() throws Exception {
        mockMvc.perform(get("/api/warehouse/datasource/types"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    @DisplayName("豁免端点保持 GET：open?code=&token= 外部契约仍可 GET（豁免清单抽查）")
    void openApiStaysGet() throws Exception {
        OpenApiController controller = new OpenApiController(publishedApiService);
        MockMvc openMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(null, new ObjectMapper()))
                .build();
        when(publishedApiService.queryOpen(eq("c1"), eq("t1"), any(), any()))
                .thenReturn(new com.aidemo.api.warehouse.provider.QueryResult());
        openMvc.perform(get("/api/warehouse/open/open?code=c1&token=t1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }
}
