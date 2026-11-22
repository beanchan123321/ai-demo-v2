//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - 构造器适配：PanelController 移除未用 chartService 依赖
package com.aidemo.api.bi.controller;

import com.aidemo.api.bi.client.DataWarehouseClient;
import com.aidemo.api.bi.service.ChartService;
import com.aidemo.api.bi.service.FilterService;
import com.aidemo.api.bi.service.LinkService;
import com.aidemo.api.bi.service.PanelService;
import com.aidemo.api.bi.service.ShareService;
import com.aidemo.api.bi.vo.ChartVO;
import com.aidemo.api.bi.vo.LinkVO;
import com.aidemo.api.bi.vo.PanelVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.handler.GlobalExceptionHandler;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * PanelController 公开链接族契约回归：
 * <ul>
 *   <li>SEC-017：/view、/view/chart-data、/view/filters 由 GET query 迁为 POST body（pwd 不再进 URL），
 *       旧 GET 映射必须删除（不留兼容双路径，公开面越小越好）；drill 的 pwd 由 query 迁入 body；</li>
 *   <li>P0-1：POST /api/bi/panel/link（铸造）与 POST /api/bi/panel/link/query（读取，URL去ID）前先做大屏写权限校验（服务层二次校验兜底）。</li>
 * </ul>
 * 网关白名单按路径前缀匹配、与 HTTP 方法无关，故 POST 后仍免登录（由网关侧配置保证，此处不覆盖）。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PanelController - 公开链接族 POST 契约与归属校验")
class PanelControllerViewContractTest {

    @Mock
    private PanelService panelService;
    @Mock
    private LinkService linkService;
    @Mock
    private ShareService shareService;
    @Mock
    private ChartService chartService;
    @Mock
    private FilterService filterService;
    @Mock
    private DataWarehouseClient dataWarehouseClient;

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = JsonMapperFactory.create();

    @BeforeEach
    void setUp() {
        PanelController controller = new PanelController(panelService, objectMapper,
                linkService, shareService, filterService, dataWarehouseClient);
        // 业务异常返回 HTTP 200 + body.code（与生产一致的 GlobalExceptionHandler；RocketMQ 依赖可空）
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(null, JsonMapperFactory.create()))
                .build();
    }

    private PanelVO linkedPanel() {
        PanelVO panel = new PanelVO();
        panel.setId(1L);
        panel.setName("运营大屏");
        return panel;
    }

    // ═══ POST /view ═══

    @Test
    @DisplayName("POST /view：body {linkId,pwd} 命中免登录查看")
    void shouldViewByPostBody() throws Exception {
        when(linkService.viewByLinkId("tok", "p")).thenReturn(linkedPanel());

        mockMvc.perform(post("/api/bi/panel/view")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"linkId\":\"tok\",\"pwd\":\"p\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        verify(linkService).viewByLinkId("tok", "p");
    }

    @Test
    @DisplayName("旧 GET /view 已删除：返回 404（方法不支持），不留兼容双路径")
    void shouldRemoveLegacyGetView() throws Exception {
        mockMvc.perform(get("/api/bi/panel/view").param("linkId", "tok").param("pwd", "p"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));
    }

    // ═══ POST /view/chart-data ═══

    @Test
    @DisplayName("POST /view/chart-data：body {linkId,chartId,pwd,customFilter} 全量迁入，密码不进取数查询")
    void shouldChartDataByPostBody() throws Exception {
        ChartVO chart = new ChartVO();
        chart.setId(5L);
        chart.setPanelId(1L);
        chart.setTableId(7L);
        chart.setType("bar");
        chart.setXAxis("city");
        chart.setYAxis("amount");
        chart.setCustomFilter("chartFilter");
        chart.setResultCount(1000);
        PanelVO panel = linkedPanel();
        panel.setCharts(List.of(chart));
        when(linkService.viewByLinkId("tok", "p")).thenReturn(panel);
        when(linkService.getContextSnapshot("tok")).thenReturn(Map.of("userId", 1L));
        when(dataWarehouseClient.getChartDataWithUserContext(anyMap(), anyMap()))
                .thenReturn(Map.of("fields", List.of(), "data", List.of(), "total", 0));

        mockMvc.perform(post("/api/bi/panel/view/chart-data")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"linkId\":\"tok\",\"chartId\":5,\"pwd\":\"p\",\"customFilter\":\"[{\\\"k\\\":\\\"v\\\"}]\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> queryCaptor = ArgumentCaptor.forClass(Map.class);
        verify(dataWarehouseClient).getChartDataWithUserContext(queryCaptor.capture(), anyMap());
        Map<String, Object> query = queryCaptor.getValue();
        assertEquals(7L, ((Number) query.get("datasetId")).longValue(), "图表绑定数据集下推");
        assertEquals("[{\"k\":\"v\"}]", query.get("customFilter"), "前端过滤条件覆盖");
        assertFalse(query.containsKey("pwd"), "密码不得进入下游取数请求");
        verify(linkService).viewByLinkId("tok", "p");
    }

    @Test
    @DisplayName("旧 GET /view/chart-data 已删除：返回 404")
    void shouldRemoveLegacyGetChartData() throws Exception {
        mockMvc.perform(get("/api/bi/panel/view/chart-data")
                        .param("linkId", "tok").param("chartId", "5").param("pwd", "p"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));
    }

    // ═══ POST /view/filters ═══

    @Test
    @DisplayName("POST /view/filters：body {linkId,pwd}，返回链接看板的过滤组件定义")
    void shouldFiltersByPostBody() throws Exception {
        when(linkService.viewByLinkId("tok", null)).thenReturn(linkedPanel());
        when(filterService.listByPanelId(1L)).thenReturn(List.of());

        mockMvc.perform(post("/api/bi/panel/view/filters")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"linkId\":\"tok\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        verify(filterService).listByPanelId(1L);
    }

    @Test
    @DisplayName("旧 GET /view/filters 已删除：返回 404")
    void shouldRemoveLegacyGetFilters() throws Exception {
        mockMvc.perform(get("/api/bi/panel/view/filters")
                        .param("linkId", "tok").param("pwd", "p"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));
    }

    // ═══ POST /view/chart-data/drill：pwd 迁入 body ═══

    @Test
    @DisplayName("POST drill：pwd 由 body 携带且从透传 map 剥离，链接校验入参不变")
    void shouldDrillWithPwdFromBody() throws Exception {
        ChartVO chart = new ChartVO();
        chart.setId(5L);
        chart.setPanelId(1L);
        chart.setTableId(7L);
        chart.setType("bar");
        PanelVO panel = linkedPanel();
        panel.setCharts(List.of(chart));
        when(linkService.viewByLinkId("tok", "p")).thenReturn(panel);
        when(linkService.getContextSnapshot("tok")).thenReturn(Map.of("userId", 1L));
        when(dataWarehouseClient.getChartDataWithUserContext(anyMap(), anyMap()))
                .thenReturn(Map.of("total", 0));

        mockMvc.perform(post("/api/bi/panel/view/chart-data/drill")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"linkId\":\"tok\",\"chartId\":5,\"pwd\":\"p\",\"xAxis\":\"region\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> queryCaptor = ArgumentCaptor.forClass(Map.class);
        verify(dataWarehouseClient).getChartDataWithUserContext(queryCaptor.capture(), anyMap());
        Map<String, Object> query = queryCaptor.getValue();
        assertEquals("region", query.get("xAxis"));
        assertFalse(query.containsKey("pwd"), "pwd 必须从透传 map 中剥离");
        assertTrue(query.containsKey("datasetId"));
    }

    // ═══ 公开链接铸造/读取的归属校验接线（P0-1） ═══

    @Test
    @DisplayName("POST /link：铸造前以网关操作人身份校验大屏写权限")
    void shouldAssureWriteAccessOnMint() throws Exception {
        when(dataWarehouseClient.getUserContext("2", null)).thenReturn(Map.of(
                "deptId", 2, "deptIds", List.of("2"), "username", "op"));
        when(linkService.getOrCreate(eq(1L), any(), eq("2"), eq("op"), eq(2L), any(), eq("op")))
                .thenReturn(new LinkVO());

        mockMvc.perform(post("/api/bi/panel/link")
                        .header("X-User-Id", "2")
                        .header("X-Operator-Name", "op")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"panelId\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        verify(panelService).assureWriteAccess(1L, "op");
        verify(linkService).getOrCreate(eq(1L), any(), eq("2"), eq("op"), eq(2L), any(), eq("op"));
    }

    @Test
    @DisplayName("POST /link：越权 → 403，且不发起下游用户上下文查询与铸造")
    void shouldRejectMintOnController() throws Exception {
        org.mockito.Mockito.doThrow(new BusinessException(403, "仅大屏创建者可执行该操作"))
                .when(panelService).assureWriteAccess(1L, "op");

        mockMvc.perform(post("/api/bi/panel/link")
                        .header("X-User-Id", "2")
                        .header("X-Operator-Name", "op")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"panelId\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(403));

        verify(dataWarehouseClient, never()).getUserContext(anyString(), anyString());
        verify(linkService, never()).getOrCreate(any(), any(), anyString(), anyString(), any(), any(), anyString());
    }

    @Test
    @DisplayName("POST /link/query：读取链接信息前同样校验写权限（token 等同发布凭证）；URL去ID 后 body {panelId}")
    //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：读端点由 GET /link?panelId= 改 POST /link/query + body
    void shouldAssureWriteAccessOnGetLink() throws Exception {
        when(linkService.getByPanelId(1L)).thenReturn(new LinkVO());

        mockMvc.perform(post("/api/bi/panel/link/query")
                        .header("X-Operator-Name", "op")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"panelId\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        verify(panelService).assureWriteAccess(1L, "op");
    }

    @Test
    @DisplayName("旧 GET /link（读）已删除：返回 404（方法不支持），铸造端点 POST /link 不受影响")
    //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID
    void shouldRemoveLegacyGetLink() throws Exception {
        mockMvc.perform(get("/api/bi/panel/link").param("panelId", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));
    }

    @Test
    @DisplayName("旧 GET /share（读列表）已删除：返回 404；新端点为 POST /share/list")
    //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID
    void shouldRemoveLegacyGetShare() throws Exception {
        mockMvc.perform(get("/api/bi/panel/share").param("panelId", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));
    }
}
