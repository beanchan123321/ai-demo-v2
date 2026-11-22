//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - SEC-009/SEC-026 DorisProvider host SSRF 收口与 JSON 取值守卫回归测试
package com.aidemo.api.warehouse.provider;

import com.aidemo.api.warehouse.service.WarehouseMetricReporter;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * SEC-009：DorisProvider 原先 {@code config.get("host").asText()} 直取拼 JDBC URL，host 未过
 * SSRF 黑名单（对齐 MysqlProvider/PostgreSQLProvider 既有写法）。本集固定"拒绝环回/元数据/
 * URL 元字符 host"回归；全部用例在建立任何网络连接之前被校验拒绝。
 */
class DorisProviderConfigGuardTest {

    private final DorisProvider provider = new DorisProvider(mock(WarehouseMetricReporter.class));

    private static String config(String host) {
        return "{\"host\":\"" + host + "\",\"port\":9030,\"database\":\"datahub\","
                + "\"username\":\"u\",\"password\":\"p\"}";
    }

    @Test
    @DisplayName("SEC-009 环回地址拒绝（checkStatus 走 getConnection 前置校验）")
    void rejectsLoopback() {
        CheckResult result = provider.checkStatus(config("127.0.0.1"));
        assertTrue(result.getMessage().contains("回环"), "应提示回环拒绝: " + result.getMessage());
    }

    @Test
    @DisplayName("SEC-009 云元数据地址拒绝")
    void rejectsCloudMetadata() {
        CheckResult result = provider.checkStatus(config("169.254.169.254"));
        assertTrue(result.getMessage().contains("回环") || result.getMessage().contains("元数据"),
                "应拒绝链路本地/元数据地址: " + result.getMessage());
    }

    @Test
    @DisplayName("SEC-026 缺失 host 时不再 NPE，校验拒绝并提示非法")
    void rejectsMissingHost() {
        CheckResult result = provider.checkStatus("{\"port\":9030}");
        assertTrue(result.getMessage().contains("不是合法的主机名或 IP 地址"),
                "缺失 host 应被拒绝: " + result.getMessage());
    }

    @Test
    @DisplayName("SEC-009 host 夹带 URL 元字符拒绝")
    void rejectsUrlMetacharHost() {
        // checkStatus 对 BusinessException 原样透传（CheckResult.failSanitized），可断言具体拒绝原因
        CheckResult result = provider.checkStatus(config("127.0.0.1?useSSL=false&x=1"));
        assertTrue(result.getMessage().contains("不是合法的主机名或 IP 地址"),
                "URL 元字符 host 应被拒绝: " + result.getMessage());
    }

    @Test
    @DisplayName("SEC-026 host 非字符串形状（JSON 对象）时拒绝而非 NPE")
    void rejectsNonStringHost() {
        CheckResult result = provider.checkStatus("{\"host\":{\"a\":1},\"port\":9030}");
        assertTrue(result.getMessage().contains("不是合法的主机名或 IP 地址"),
                "非字符串 host 应被拒绝: " + result.getMessage());
    }
}
