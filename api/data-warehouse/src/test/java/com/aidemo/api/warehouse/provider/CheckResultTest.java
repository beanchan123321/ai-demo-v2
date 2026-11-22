//@AI-GEN:2026-11-05 [NEW] by [Deepseek-V4.1-Flash] ZR - 连接测试错误信息分层：业务校验原样回显，驱动异常脱敏
package com.aidemo.api.warehouse.provider;

import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.ConnectException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * 连接测试失败信息分层回归：业务校验异常（SSRF 白名单等）回显原文，
 * 驱动/网络异常仍走分类脱敏，避免把内网拓扑细节暴露给前端。
 */
class CheckResultTest {

    @Test
    @DisplayName("业务校验异常原样回显（用户可据以修正配置）")
    void businessExceptionMessageIsSurfaced() {
        String raw = "数据源配置非法：JDBC 连接地址指向内网地址 192.168.20.90，如需连接请联系管理员加入内网白名单";
        CheckResult result = CheckResult.failSanitized("MySQL ", new BusinessException(raw));

        assertFalse(result.isSuccess());
        assertEquals("MySQL 连接失败：" + raw, result.getMessage());
    }

    @Test
    @DisplayName("驱动/网络异常仍分类脱敏，不回显原始异常文本")
    void driverExceptionIsSanitized() {
        CheckResult result = CheckResult.failSanitized("MySQL ", new ConnectException("Connection refused: 192.168.20.90:3306"));

        assertFalse(result.isSuccess());
        assertEquals("MySQL 连接失败：端口不通，请检查主机/端口与白名单", result.getMessage());
    }

    @Test
    @DisplayName("业务异常被包装在 cause 链中时同样回显")
    void wrappedBusinessExceptionIsSurfaced() {
        String raw = "数据源配置非法：JDBC 连接地址指向内网地址 192.168.20.90，如需连接请联系管理员加入内网白名单";
        Exception wrapped = new RuntimeException("connect failed", new BusinessException(raw));

        assertEquals("MySQL 连接失败：" + raw, CheckResult.failSanitized("MySQL ", wrapped).getMessage());
    }
}
