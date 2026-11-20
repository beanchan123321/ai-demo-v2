//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S1068：删除未用字段 objectMapper
package com.aidemo.api.log.controller;

import com.aidemo.api.log.entity.AccessAuditLog;
import com.aidemo.api.log.entity.OperationExceptionLog;
import com.aidemo.api.log.entity.UserOperationLog;
import com.aidemo.api.log.service.AccessAuditLogService;
import com.aidemo.api.log.service.OperationExceptionLogService;
import com.aidemo.api.log.service.UserOperationLogService;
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

import java.util.stream.Stream;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * admin-log「URL 去 ID」契约回归（契约 .deploy26/CONTRACT-URL-DEID.md，Wave B）：
 * <ul>
 *   <li>3 个路径变量端点 GET /operation/{id}、/exception/{id}、/access/{id} 翻转为
 *       POST .../detail + body {"id":…}——旧路径变量 GET 一律不再映射（404，路径变量一并消除）；</li>
 *   <li>operation/page、operation/export、exception/page、access/page、audit-logs 分页与 verify
 *       均无 ID 类参数，保持 GET（契约豁免）；</li>
 *   <li>api_path /api/log 为裸路径条目（init.sql 579-585），方法无关，零种子改动。</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("admin-log URL去ID 契约：路径变量端点 GET→POST 翻转与旧路径删除")
class UrlDeIdContractTest {

    @Mock private UserOperationLogService userOperationLogService;
    @Mock private OperationExceptionLogService operationExceptionLogService;
    @Mock private AccessAuditLogService accessAuditLogService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        LogController controller = new LogController(
                userOperationLogService, operationExceptionLogService, accessAuditLogService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(null, JsonMapperFactory.create()))
                .build();
    }

    /** 全部被翻转端点的旧 GET 形态（路径变量）：一律应 404，路径变量不再存在 */
    static Stream<String> flippedLegacyGetUrls() {
        return Stream.of(
                "/api/log/operation/1",
                "/api/log/exception/2",
                "/api/log/access/3");
    }

    @ParameterizedTest(name = "[{index}] 旧 GET 已删除：{0}")
    @DisplayName("全部被翻转端点：旧 GET（路径变量）一律 404，ID 不再出现在 URL")
    @MethodSource("flippedLegacyGetUrls")
    void legacyGetShouldBeGone(String url) throws Exception {
        mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));
    }

    @Test
    @DisplayName("POST /operation/detail：body {id} 命中详情（含大字段），Service 调用不变")
    void operationDetailByPostBody() throws Exception {
        when(userOperationLogService.getById(1L)).thenReturn(new UserOperationLog());
        mockMvc.perform(post("/api/log/operation/detail")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(userOperationLogService).getById(1L);
    }

    @Test
    @DisplayName("POST /operation/detail：body 缺 id → 400（@NotNull 生效）")
    void operationDetailMissingIdShould400() throws Exception {
        mockMvc.perform(post("/api/log/operation/detail")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400));
        verify(userOperationLogService, never()).getById(org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("POST /exception/detail：body {id} 命中异常详情")
    void exceptionDetailByPostBody() throws Exception {
        when(operationExceptionLogService.getById(2L)).thenReturn(new OperationExceptionLog());
        mockMvc.perform(post("/api/log/exception/detail")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(operationExceptionLogService).getById(2L);
    }

    @Test
    @DisplayName("POST /access/detail：body {id} 命中访问审计详情")
    void accessDetailByPostBody() throws Exception {
        when(accessAuditLogService.getById(3L)).thenReturn(new AccessAuditLog());
        mockMvc.perform(post("/api/log/access/detail")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(accessAuditLogService).getById(3L);
    }

    @Test
    @DisplayName("豁免端点保持 GET：/operation/page（查询对象无 ID 类字段，契约豁免清单抽查）")
    void exemptPageStaysGet() throws Exception {
        when(userOperationLogService.page(org.mockito.ArgumentMatchers.any()))
                .thenReturn(com.aidemo.common.result.PageResult.of(java.util.List.of(), 0L, 1, 10));
        mockMvc.perform(get("/api/log/operation/page").param("pageNum", "1").param("pageSize", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }
}
