//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - SEC-009 SSRF 出站点收口回归测试：checkStatus/fetchApiData/batchTestAll/fetchRawJson/getOAuth2Token 五个出站点内网黑名单
package com.aidemo.api.warehouse.provider;

import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SEC-009：ApiProvider 原先仅 fetchRawJson 接入 assertSafeTarget，其余出站点（checkStatus/
 * fetchApiData 含分页/batchTestAll/getOAuth2Token）可直接探测内网。本集固定"全部出站点拒绝内网目标"的回归。
 * 校验发生在建连之前，测试不需要真实网络。
 */
class ApiProviderSsrfTest {

    private final ApiProvider provider = new ApiProvider();

    private static final String LOOPBACK_URL =
            "{\"apiDefinitions\":[{\"url\":\"http://127.0.0.1:8080/api\"}]}";

    @Test
    @DisplayName("SEC-009 checkStatus 拒绝环回地址")
    void checkStatusRejectsLoopback() {
        CheckResult result = provider.checkStatus(LOOPBACK_URL);
        assertFalse(result.isSuccess(), "环回地址不应连接成功");
        assertTrue(result.getMessage().contains("内网/环回"), "应提示内网/环回拒绝: " + result.getMessage());
    }

    @Test
    @DisplayName("SEC-009 fetchApiData 拒绝环回/内网/元数据地址")
    void fetchApiDataRejectsInternalTargets() {
        for (String url : new String[]{
                "http://127.0.0.1:8080/api",
                "http://192.168.1.10/api",
                "http://169.254.169.254/latest/meta-data"}) {
            String config = "{\"apiDefinitions\":[{\"url\":\"" + url + "\"}]}";
            BusinessException ex = assertThrows(BusinessException.class,
                    () -> provider.fetchApiData(config, 0), "应拒绝: " + url);
            assertTrue(ex.getMessage().contains("内网/环回") || ex.getMessage().contains("本机或云元数据"),
                    "拒绝文案应说明内网/环回: " + ex.getMessage());
        }
    }

    @Test
    @DisplayName("SEC-009 fetchApiData 游标分页每一页均校验（首页即拒绝）")
    void fetchApiDataCursorPaginationValidated() {
        String config = "{\"apiDefinitions\":[{\"url\":\"http://127.0.0.1/x\","
                + "\"pagination\":{\"mode\":\"cursor\",\"pageTokenParam\":\"pt\",\"pageSizeParam\":\"ps\","
                + "\"responseTokenPath\":\"$.next\"}}]}";
        assertThrows(BusinessException.class, () -> provider.fetchApiData(config, 0));
    }

    @Test
    @DisplayName("SEC-009 batchTestAll 逐 API 报告内网拒绝且不回显原始异常")
    void batchTestAllReportsInternalRejection() {
        String config = "{\"apiDefinitions\":["
                + "{\"name\":\"a\",\"url\":\"http://127.0.0.1/x\"},"
                + "{\"name\":\"b\",\"url\":\"http://localhost/y\"}]}";
        List<Map<String, Object>> rows = provider.batchTestAll(config);
        assertEquals(2, rows.size());
        for (Map<String, Object> row : rows) {
            assertEquals(Boolean.FALSE, row.get("success"), "内网目标应失败");
            String message = String.valueOf(row.get("message"));
            assertTrue(message.contains("内网/环回"), "行内消息应说明内网拒绝: " + message);
        }
    }

    @Test
    @DisplayName("SEC-009 fetchRawJson 仍拒绝内网（校验已上移 buildRequest）")
    void fetchRawJsonStillRejectsLoopback() throws Exception {
        com.fasterxml.jackson.databind.JsonNode config =
                new com.fasterxml.jackson.databind.ObjectMapper().readTree(
                        "{\"apiDefinitions\":[{\"url\":\"http://127.0.0.1/x\"}]}");
        assertThrows(BusinessException.class,
                () -> provider.fetchRawJson(config.get("apiDefinitions").get(0), config));
    }

    @Test
    @DisplayName("SEC-009 OAuth2 tokenUrl 出站点拒绝内网（含 localhost）")
    void oauth2TokenUrlRejected() {
        String config = "{\"apiDefinitions\":[{\"url\":\"http://127.0.0.1/x\",\"auth\":{"
                + "\"type\":\"oauth2\",\"tokenUrl\":\"http://localhost:9999/token\",\"clientId\":\"c\"}}]}";
        BusinessException ex = assertThrows(BusinessException.class,
                () -> provider.fetchApiData(config, 0));
        assertTrue(ex.getMessage().contains("内网/环回"), "tokenUrl 应被拒绝: " + ex.getMessage());
    }

    @Test
    @DisplayName("SEC-009 非法 tokenUrl（非 http/https）拒绝")
    void oauth2InvalidTokenUrlRejected() {
        String config = "{\"apiDefinitions\":[{\"url\":\"http://127.0.0.1/x\",\"auth\":{"
                + "\"type\":\"oauth2\",\"tokenUrl\":\"ftp://x/token\",\"clientId\":\"c\"}}]}";
        BusinessException ex = assertThrows(BusinessException.class,
                () -> provider.fetchApiData(config, 0));
        assertTrue(ex.getMessage().contains("tokenUrl"), "应提示 tokenUrl 非法: " + ex.getMessage());
    }

    @Test
    @DisplayName("SEC-009 CGNAT 段（100.64.0.0/10）拒绝")
    void cgnatSegmentRejected() {
        String config = "{\"apiDefinitions\":[{\"url\":\"http://100.64.0.1/x\"}]}";
        assertThrows(BusinessException.class, () -> provider.fetchApiData(config, 0));
    }
}
