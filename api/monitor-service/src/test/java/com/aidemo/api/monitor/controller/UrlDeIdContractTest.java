//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB - 架构债 A13：AI 报告（report/**）代码已下线，移除对应契约断言
package com.aidemo.api.monitor.controller;

import com.aidemo.api.monitor.dto.IdRequest;
import com.aidemo.api.monitor.dto.MonitorLogPageQuery;
import com.aidemo.api.monitor.dto.NotificationHistoryPageQuery;
import com.aidemo.api.monitor.entity.MonitorNotificationHistory;
import com.aidemo.api.monitor.entity.MonitorRule;
import com.aidemo.api.monitor.mapper.DatasetRefMapper;
import com.aidemo.api.monitor.mapper.MonitorLogMapper;
import com.aidemo.api.monitor.service.AlertEventService;
import com.aidemo.api.monitor.service.MonitorRuleService;
import com.aidemo.api.monitor.service.NotificationChannelService;
import com.aidemo.api.monitor.service.NotificationHistoryService;
import com.aidemo.api.monitor.service.SchedulerService;
import com.aidemo.api.monitor.support.ButtonPermissionChecker;
import com.aidemo.common.handler.GlobalExceptionHandler;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.util.JsonMapperFactory;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * monitor-service「URL 去 ID」契约回归（契约 .deploy26/CONTRACT-URL-DEID.md，Wave B）：
 * <ul>
 *   <li>10 个含 ID 类参数的 GET 端点翻转为 POST + JSON body——旧 GET 一律不再映射（404）：
 *       rule/page、rule/detail、alert-event/detail、alert-event/export（ids 列表）、log/page（ruleId）、
 *       refs/by-dataset（datasetId）、history/page（ruleId）、history/detail、channel/page、channel/detail；</li>
 *   <li>豁免端点（alert-event/page、alert-event/unread 仅 limit——契约豁免清单明列）保持 GET；</li>
 *   <li>refs/by-dataset 为服务间调用入口，data-warehouse 的 MonitorRefClient 已同批锁步翻转。</li>
 * </ul>
 * api_path 覆盖核对：/api/monitor、/api/monitor/rule 等均为裸路径条目（init.sql / zz-add-monitor 相关种子），
 * 方法无关，零种子改动；全仓无 METHOD: 形态条目。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("monitor-service URL去ID 契约：GET→POST 翻转与旧 GET 删除")
class UrlDeIdContractTest {

    @Mock private MonitorRuleService monitorRuleService;
    @Mock private SchedulerService schedulerService;
    @Mock private ButtonPermissionChecker buttonPermissionChecker;
    @Mock private AlertEventService alertEventService;
    @Mock private NotificationHistoryService notificationHistoryService;
    @Mock private NotificationChannelService notificationChannelService;
    @Mock private MonitorLogMapper monitorLogMapper;
    @Mock private DatasetRefMapper datasetRefMapper;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        MonitorRuleController ruleController =
                new MonitorRuleController(monitorRuleService, schedulerService, buttonPermissionChecker);
        AlertEventController alertEventController =
                new AlertEventController(alertEventService, notificationHistoryService, buttonPermissionChecker);
        MonitorLogController monitorLogController = new MonitorLogController(monitorLogMapper);
        DatasetRefController datasetRefController = new DatasetRefController(datasetRefMapper);
        NotificationHistoryController historyController =
                new NotificationHistoryController(notificationHistoryService, buttonPermissionChecker);
        AlertChannelController channelController =
                new AlertChannelController(notificationChannelService, buttonPermissionChecker);
        mockMvc = MockMvcBuilders.standaloneSetup(
                        ruleController, alertEventController, monitorLogController, datasetRefController,
                        historyController, channelController)
                .setControllerAdvice(new GlobalExceptionHandler(null, JsonMapperFactory.create()))
                .build();
    }

    /** 全部被翻转端点的旧 GET 形态：一律应 404（方法不支持/无映射），ID 不再出现在 URL */
    static Stream<String> flippedLegacyGetUrls() {
        return Stream.of(
                "/api/monitor/rule/page?pageNum=1&pageSize=10",
                "/api/monitor/rule/detail?id=1",
                "/api/monitor/alert-event/detail?id=1",
                "/api/monitor/alert-event/export?ids=1&ids=2",
                "/api/monitor/log/page?ruleId=1",
                "/api/monitor/refs/by-dataset?datasetId=1",
                "/api/monitor/history/page?ruleId=1",
                "/api/monitor/history/detail?id=1",
                "/api/monitor/channel/page?pageNum=1&pageSize=10",
                "/api/monitor/channel/detail?id=1");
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
    @DisplayName("POST /rule/detail：body {id}（复用 IdRequest），Service 调用不变")
    void ruleDetailByPostBody() throws Exception {
        when(monitorRuleService.getById(1L)).thenReturn(new MonitorRule());
        mockMvc.perform(post("/api/monitor/rule/detail")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(monitorRuleService).getById(1L);
    }

    @Test
    @DisplayName("POST /alert-event/detail：body {id}，返回事件 + 通知历史聚合不变")
    void alertEventDetailByPostBody() throws Exception {
        when(alertEventService.getById(42L, 2L)).thenReturn(new com.aidemo.api.monitor.entity.MonitorAlertEvent());
        when(notificationHistoryService.listByEventId(2L)).thenReturn(List.of());
        mockMvc.perform(post("/api/monitor/alert-event/detail")
                        .header("X-User-Id", "42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(alertEventService).getById(42L, 2L);
        verify(notificationHistoryService).listByEventId(2L);
    }

    @Test
    @DisplayName("POST /alert-event/export：body {ids,keyword,alertLevel}（ids 为 ID 类参数列表），X-User-Id 透传不变")
    void alertEventExportByPostBody() throws Exception {
        mockMvc.perform(post("/api/monitor/alert-event/export")
                        .header("X-User-Id", "42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[1,2],\"keyword\":\"cpu\",\"alertLevel\":\"high\"}"))
                .andExpect(status().isOk());
        verify(alertEventService).export(eq(42L), eq(List.of(1L, 2L)), eq("cpu"), eq(null), eq("high"), eq(null), any());
    }

    @Test
    @DisplayName("POST /log/page：body {ruleId,startTime,endTime,pageNum,pageSize}（新 MonitorLogPageQuery）")
    void monitorLogPageByPostBody() throws Exception {
        when(monitorLogMapper.countByRuleId(eq(3L), any(), any(), eq(10000))).thenReturn(1L);
        when(monitorLogMapper.selectByRuleIdPage(eq(3L), any(), any(), eq(0), eq(50)))
                .thenReturn(List.of());
        mockMvc.perform(post("/api/monitor/log/page")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ruleId\":3,\"pageNum\":1,\"pageSize\":50}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(monitorLogMapper).countByRuleId(eq(3L), any(), any(), eq(10000));
    }

    @Test
    @DisplayName("POST /refs/by-dataset：body {datasetId}（data-warehouse MonitorRefClient 已锁步翻转）")
    void refsByDatasetByPostBody() throws Exception {
        when(datasetRefMapper.selectRefsByDataset(4L)).thenReturn(List.of(Map.of("id", 1L)));
        mockMvc.perform(post("/api/monitor/refs/by-dataset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"datasetId\":4}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(datasetRefMapper).selectRefsByDataset(4L);
    }

    @Test
    @DisplayName("POST /history/page：body {ruleId,ruleName}（新 NotificationHistoryPageQuery），出参掩码保留")
    void historyPageByPostBody() throws Exception {
        MonitorNotificationHistory masked = new MonitorNotificationHistory();
        when(notificationHistoryService.page(eq(5L), eq(null), eq(null), eq(null), eq(1), eq(20)))
                .thenReturn(PageResult.of(List.of(masked), 1L, 1, 20));
        mockMvc.perform(post("/api/monitor/history/page")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ruleId\":5,\"pageNum\":1,\"pageSize\":20}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(notificationHistoryService).page(eq(5L), eq(null), eq(null), eq(null), eq(1), eq(20));
    }

    @Test
    @DisplayName("POST /history/detail：body {id} + monitor:history:view 按钮校验保留")
    void historyDetailByPostBody() throws Exception {
        when(notificationHistoryService.getById(6L)).thenReturn(new MonitorNotificationHistory());
        mockMvc.perform(post("/api/monitor/history/detail")
                        .header("X-Operator-Id", "42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":6}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(buttonPermissionChecker).require("42", "monitor:history:view");
        verify(notificationHistoryService).getById(6L);
    }

    @Test
    @DisplayName("POST /channel/detail：body {id} + monitor:channel:view 按钮校验保留")
    void channelDetailByPostBody() throws Exception {
        when(notificationChannelService.getById(7L)).thenReturn(new com.aidemo.api.monitor.entity.NotificationChannel());
        mockMvc.perform(post("/api/monitor/channel/detail")
                        .header("X-Operator-Id", "42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":7}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(buttonPermissionChecker).require("42", "monitor:channel:view");
        verify(notificationChannelService).getById(7L);
    }

    @Test
    @DisplayName("豁免端点保持 GET：alert-event/page（非 ID 筛选）、alert-event/unread（仅 limit，契约豁免清单明列）")
    void exemptEndpointsStayGet() throws Exception {
        when(alertEventService.page(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(PageResult.of(List.of(), 0L, 1, 20));
        when(alertEventService.listUnread(any(), eq(20))).thenReturn(List.of());
        mockMvc.perform(get("/api/monitor/alert-event/page")
                        .param("pageNum", "1").param("pageSize", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        mockMvc.perform(get("/api/monitor/alert-event/unread"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(alertEventService).page(any(), any(), any(), any(), any(), any(), any());
        verify(alertEventService).listUnread(any(), eq(20));
    }
}
