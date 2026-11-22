//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - 构造器适配：MeetingBoardController 移除未用 objectMapper 依赖
//@AI-GEN:2026-11-15 [MOD] by [GLM] CHB COD-AUTH 读路径收口适配：FilterController 构造注入 PanelService；
// /share/list、/filter/list 断言 assureWriteAccess 前置；permission list 与 template/usages 签名加 operator
package com.aidemo.api.bi.controller;

import com.aidemo.api.bi.client.DataWarehouseClient;
import com.aidemo.api.bi.mapper.BiMeetingBoardSettingMapper;
import com.aidemo.api.bi.service.ChartService;
import com.aidemo.api.bi.service.FavoriteService;
import com.aidemo.api.bi.service.FilterService;
import com.aidemo.api.bi.service.LinkService;
import com.aidemo.api.bi.service.MeetingBoardService;
import com.aidemo.api.bi.service.PanelService;
import com.aidemo.api.bi.service.PermissionService;
import com.aidemo.api.bi.service.ShareService;
import com.aidemo.api.bi.service.TemplateService;
import com.aidemo.api.bi.vo.ChartVO;
import com.aidemo.api.bi.vo.PanelVO;
import com.aidemo.api.bi.vo.ShareVO;
import com.aidemo.api.bi.vo.TemplateUsageVO;
import com.aidemo.api.bi.vo.TemplateVO;
import com.aidemo.common.handler.GlobalExceptionHandler;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.util.Map;
import java.util.stream.Stream;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * data-bi「URL 去 ID」契约回归（契约 .deploy26/CONTRACT-URL-DEID.md，Wave A）：
 * <ul>
 *   <li>全部 19 个含 ID 类参数的 GET 端点已翻转为 POST + JSON body——旧 GET 一律不再映射（404）；</li>
 *   <li>旧 GET /panel/link、/panel/share 与既有 POST（铸造/分享）冲突，读端点分别改子路径
 *       /link/query、/share/list（裸路径 api_path /api/bi/panel 前缀匹配覆盖，零种子改动）；</li>
 *   <li>favorite/check 复用 FavoriteToggleRequest（targetType+targetId）；meeting-board 族 orgId 可空
 *       （body 不传该字段即查全部组织，语义与原可空参数一致）；</li>
 *   <li>豁免端点（tree/my-published/home/home-scope/list、template/list、favorite/list）保持 GET。</li>
 * </ul>
 * 覆盖的被翻转端点（api_path 均为裸路径条目，方法无关，零种子改动）：
 * chart/detail|list、panel/detail|published|published/chart-data|export-template|publish-info|link(query)|share(list)|refs/by-dataset、
 * favorite/check、filter/list、permission/row/list|field/list、template/detail|usages、meeting-board/month|day|day-detail。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("data-bi URL去ID 契约：GET→POST 翻转与旧 GET 删除")
class UrlDeIdContractTest {

    @Mock private ChartService chartService;
    @Mock private PanelService panelService;
    @Mock private DataWarehouseClient dataWarehouseClient;
    @Mock private FilterService filterService;
    @Mock private FavoriteService favoriteService;
    @Mock private PermissionService permissionService;
    @Mock private TemplateService templateService;
    @Mock private MeetingBoardService meetingBoardService;
    @Mock private LinkService linkService;
    @Mock private ShareService shareService;

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = JsonMapperFactory.create();

    @BeforeEach
    void setUp() {
        ChartController chartController = new ChartController(chartService, panelService, dataWarehouseClient);
        PanelController panelController = new PanelController(panelService, objectMapper,
                linkService, shareService, filterService, dataWarehouseClient);
        //@AI-GEN:2026-11-15 [MOD] by [GLM] CHB COD-AUTH：FilterController 构造注入 PanelService（/list 写权限前置）
        FilterController filterController = new FilterController(filterService, panelService);
        FavoriteController favoriteController = new FavoriteController(favoriteService);
        PermissionController permissionController = new PermissionController(permissionService);
        TemplateController templateController = new TemplateController(templateService);
        MeetingBoardController meetingBoardController =
                new MeetingBoardController(meetingBoardService, settingMapper());
        mockMvc = MockMvcBuilders.standaloneSetup(
                        chartController, panelController, filterController, favoriteController,
                        permissionController, templateController, meetingBoardController)
                .setControllerAdvice(new GlobalExceptionHandler(null, JsonMapperFactory.create()))
                .build();
    }

    private BiMeetingBoardSettingMapper settingMapper() {
        return org.mockito.Mockito.mock(BiMeetingBoardSettingMapper.class);
    }

    /** 全部被翻转端点的旧 GET 形态：一律应 404（方法不支持/无映射），ID 不再出现在 URL */
    static Stream<String> flippedLegacyGetUrls() {
        return Stream.of(
                "/api/bi/chart/detail?id=1",
                "/api/bi/chart/list?panelId=1",
                "/api/bi/panel/detail?id=1",
                "/api/bi/panel/published?id=1",
                "/api/bi/panel/published/chart-data?panelId=1&chartId=2",
                "/api/bi/panel/export-template?id=1",
                "/api/bi/panel/publish-info?id=1",
                "/api/bi/panel/link?panelId=1",
                "/api/bi/panel/share?panelId=1",
                "/api/bi/panel/refs/by-dataset?datasetId=1",
                "/api/bi/favorite/check?targetType=panel&targetId=1",
                "/api/bi/filter/list?panelId=1",
                "/api/bi/permission/row/list?datasetId=1",
                "/api/bi/permission/field/list?datasetId=1",
                "/api/bi/template/detail?id=1",
                "/api/bi/template/usages?id=1",
                "/api/bi/meeting-board/month?year=2026&month=11",
                "/api/bi/meeting-board/day?date=2026-11-11",
                "/api/bi/meeting-board/day-detail?date=2026-11-11");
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
    @DisplayName("POST /chart/detail：body {id} 命中详情并校验大屏读权限")
    void chartDetailByPostBody() throws Exception {
        ChartVO chart = new ChartVO();
        chart.setId(1L);
        chart.setPanelId(9L);
        when(chartService.getById(1L)).thenReturn(chart);
        mockMvc.perform(post("/api/bi/chart/detail")
                        .header("X-User-Id", "42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(chartService).getById(1L);
        verify(panelService).ensurePanelReadAccess(9L, 42L);
    }

    @Test
    @DisplayName("POST /chart/list：body {panelId}（新 PanelIdSo）")
    void chartListByPostBody() throws Exception {
        when(chartService.listByPanelId(9L)).thenReturn(List.of());
        mockMvc.perform(post("/api/bi/chart/list")
                        .header("X-User-Id", "42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"panelId\":9}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(panelService).ensurePanelReadAccess(9L, 42L);
        verify(chartService).listByPanelId(9L);
    }

    @Test
    @DisplayName("POST /panel/published/chart-data：body {panelId,chartId,customFilter} 全量迁入")
    void publishedChartDataByPostBody() throws Exception {
        ChartVO chart = new ChartVO();
        chart.setId(2L);
        chart.setPanelId(1L);
        chart.setTableId(7L);
        chart.setType("bar");
        chart.setXAxis("city");
        chart.setYAxis("amount");
        when(panelService.getPublishedChartVO(1L, 2L)).thenReturn(chart);
        //@AI-GEN:2026-11-13 [FIX] by [GLM] CHB 存量失败修复：控制器 11-11（问题31）改调 3 参 getChartData(query,userId,operator)，
        // 本用例桩仍打 1 参旧重载，Mockito 不匹配返回 null → 500。桩与捕获同步翻到 3 参。
        when(dataWarehouseClient.getChartData(any(), any(), any())).thenReturn(Map.of("total", 0));
        mockMvc.perform(post("/api/bi/panel/published/chart-data")
                        .header("X-User-Id", "42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"panelId\":1,\"chartId\":2,\"customFilter\":\"f=1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(panelService).ensurePublishedAccess(1L, 42L);
        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<Map<String, Object>> captor = org.mockito.ArgumentCaptor.forClass(Map.class);
        verify(dataWarehouseClient).getChartData(captor.capture(), eq("42"), isNull());
        org.junit.jupiter.api.Assertions.assertEquals(7L, ((Number) captor.getValue().get("datasetId")).longValue());
        org.junit.jupiter.api.Assertions.assertEquals("f=1", captor.getValue().get("customFilter"));
    }

    @Test
    @DisplayName("POST /panel/refs/by-dataset：body {datasetId}（data-warehouse DataBiClient 已同步翻转）")
    void refsByDatasetByPostBody() throws Exception {
        when(panelService.listRefPanelsByDataset(6L)).thenReturn(List.of(Map.of("id", 1L)));
        mockMvc.perform(post("/api/bi/panel/refs/by-dataset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"datasetId\":6}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(panelService).listRefPanelsByDataset(6L);
    }

    @Test
    @DisplayName("POST /panel/link/query：body {panelId}（冲突改径），写权限校验保留")
    void linkQueryByPostBody() throws Exception {
        when(linkService.getByPanelId(3L)).thenReturn(new com.aidemo.api.bi.vo.LinkVO());
        mockMvc.perform(post("/api/bi/panel/link/query")
                        .header("X-Operator-Name", "op")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"panelId\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(panelService).assureWriteAccess(3L, "op");
        verify(linkService).getByPanelId(3L);
    }

    @Test
    @DisplayName("POST /panel/share/list：body {panelId}（冲突改径），写权限校验前置")
    //@AI-GEN:2026-11-15 [MOD] by [GLM] CHB COD-AUTH：分享配置属创建者管理，读列表前 assureWriteAccess
    void shareListByPostBody() throws Exception {
        when(shareService.listByPanelId(3L)).thenReturn(List.of(new ShareVO()));
        mockMvc.perform(post("/api/bi/panel/share/list")
                        .header("X-Operator-Name", "op")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"panelId\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(panelService).assureWriteAccess(3L, "op");
        verify(shareService).listByPanelId(3L);
    }

    @Test
    @DisplayName("POST /favorite/check：body {targetType,targetId}（复用 FavoriteToggleRequest）")
    void favoriteCheckByPostBody() throws Exception {
        when(favoriteService.isFavorite(42L, "panel", 3L)).thenReturn(true);
        mockMvc.perform(post("/api/bi/favorite/check")
                        .header("X-User-Id", "42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"panel\",\"targetId\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(true));
        verify(favoriteService).isFavorite(42L, "panel", 3L);
    }

    @Test
    @DisplayName("POST /favorite/check：body 缺 targetId → 400（@NotNull 生效）")
    void favoriteCheckMissingTargetIdShould400() throws Exception {
        mockMvc.perform(post("/api/bi/favorite/check")
                        .header("X-User-Id", "42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"panel\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400));
        verify(favoriteService, never()).isFavorite(any(), any(), any());
    }

    @Test
    @DisplayName("POST /filter/list：body {panelId}，写权限校验前置")
    //@AI-GEN:2026-11-15 [MOD] by [GLM] CHB COD-AUTH：过滤组件属大屏编辑配置，读口径取写权限
    void filterListByPostBody() throws Exception {
        when(filterService.listByPanelId(3L)).thenReturn(List.of());
        mockMvc.perform(post("/api/bi/filter/list")
                        .header("X-Operator-Name", "op")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"panelId\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(panelService).assureWriteAccess(3L, "op");
        verify(filterService).listByPanelId(3L);
    }

    @Test
    @DisplayName("POST /permission/row/list 与 /field/list：body {datasetId}，operator 下传按创建者隔离")
    //@AI-GEN:2026-11-15 [MOD] by [GLM] CHB COD-AUTH：list 读路径按 create_by=operator 隔离
    void permissionListsByPostBody() throws Exception {
        when(permissionService.listRowPermissions(6L, "op")).thenReturn(List.of());
        when(permissionService.listFieldPermissions(6L, "op")).thenReturn(List.of());
        mockMvc.perform(post("/api/bi/permission/row/list")
                        .header("X-Operator-Name", "op")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"datasetId\":6}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        mockMvc.perform(post("/api/bi/permission/field/list")
                        .header("X-Operator-Name", "op")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"datasetId\":6}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(permissionService).listRowPermissions(6L, "op");
        verify(permissionService).listFieldPermissions(6L, "op");
    }

    @Test
    @DisplayName("POST /template/detail 与 /usages：body {id}，usages 下传 operator 做模板归属校验")
    //@AI-GEN:2026-11-15 [MOD] by [GLM] CHB COD-AUTH：usages 仅模板创建者可查
    void templateDetailAndUsagesByPostBody() throws Exception {
        when(templateService.getById(4L)).thenReturn(new TemplateVO());
        when(templateService.listUsages(4L, "op")).thenReturn(List.of(new TemplateUsageVO()));
        mockMvc.perform(post("/api/bi/template/detail")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":4}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        mockMvc.perform(post("/api/bi/template/usages")
                        .header("X-Operator-Name", "op")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":4}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(templateService).getById(4L);
        verify(templateService).listUsages(4L, "op");
    }

    @Test
    @DisplayName("POST /meeting-board/month：body {year,month}（orgId 不传=查全部组织，可空语义保留）")
    void meetingBoardMonthByPostBody() throws Exception {
        when(meetingBoardService.monthBoard(2026, 11, null, null)).thenReturn(Map.of());
        mockMvc.perform(post("/api/bi/meeting-board/month")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"year\":2026,\"month\":11}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(meetingBoardService).monthBoard(2026, 11, null, null);
    }

    @Test
    @DisplayName("POST /meeting-board/day 与 /day-detail：body {date,orgId,supportStaffs}（orgId 可空）")
    void meetingBoardDayByPostBody() throws Exception {
        when(meetingBoardService.dayBoard("2026-11-11", 5L, "张三")).thenReturn(Map.of());
        when(meetingBoardService.dayBoardDetail("2026-11-11", null, null)).thenReturn(Map.of());
        mockMvc.perform(post("/api/bi/meeting-board/day")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"2026-11-11\",\"orgId\":5,\"supportStaffs\":\"张三\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        mockMvc.perform(post("/api/bi/meeting-board/day-detail")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"2026-11-11\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(meetingBoardService).dayBoard("2026-11-11", 5L, "张三");
        verify(meetingBoardService).dayBoardDetail("2026-11-11", null, null);
    }

    @Test
    @DisplayName("豁免端点保持 GET：panel/tree?keyword=（keyword 非 ID 类参数，契约豁免清单抽查）")
    void exemptTreeStaysGet() throws Exception {
        //@AI-GEN:2026-11-13 [MOD] by [GLM] CHB tree 增加操作人可见性过滤三参（草稿私有/发布范围收敛）
        when(panelService.tree(eq("销售"), isNull(), isNull())).thenReturn(List.of(new PanelVO()));
        mockMvc.perform(get("/api/bi/panel/tree").param("keyword", "销售"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(panelService).tree("销售", null, null);
    }

    @Test
    @DisplayName("豁免端点保持 GET：template/list、favorite/list（无 URL ID 参数，契约豁免清单抽查）")
    void exemptListEndpointsStayGet() throws Exception {
        when(templateService.list()).thenReturn(List.of());
        when(favoriteService.listByUser(eq(42L), any())).thenReturn(List.of());
        mockMvc.perform(get("/api/bi/template/list"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        mockMvc.perform(get("/api/bi/favorite/list")
                        .header("X-User-Id", "42")
                        .param("targetType", "panel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(templateService).list();
        verify(favoriteService).listByUser(eq(42L), eq("panel"));
    }
}
