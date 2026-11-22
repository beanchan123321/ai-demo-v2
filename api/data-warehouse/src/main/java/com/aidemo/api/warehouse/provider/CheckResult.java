//@AI-GEN:2026-11-05 [MOD] by [Deepseek-V4.1-Flash] ZR - 连接测试：业务校验异常原样回显，驱动/网络异常继续脱敏
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3776：classifyFailure 的 SQLException 分支提取为 classifySqlFailure
package com.aidemo.api.warehouse.provider;

import com.aidemo.common.exception.BusinessException;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.sql.SQLException;

/**
 * 数据源连通性测试结果
 */
@Slf4j
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CheckResult {
    private boolean success;
    private String message;
    private String version;

    public static CheckResult ok(String version) {
        return new CheckResult(true, "连接成功", version);
    }

    public static CheckResult fail(String message) {
        return new CheckResult(false, message, null);
    }

    /**
     * 【等保2.0 B3-6】连接测试失败信息脱敏。JDBC/HTTP 原始异常常带账号、内网 IP、主机名、
     * URL 路径与驱动版本，直接回显等于泄露基础设施拓扑；前端只给可操作的分类提示，
     * 完整异常落服务端日志。
     *
     * <p>业务校验异常（{@link BusinessException}，如 SSRF 白名单、参数非法）例外：
     * 其消息由“用户自己填写的配置 + 固定提示”组成，回显不增加任何信息量，
     * 且是用户唯一可据以修正配置的线索，故原样返回；驱动/网络异常仍走分类脱敏。
     * //@AI-GEN:2026-11-05 [MOD] by [Deepseek-V4.1-Flash] ZR
     */
    public static CheckResult failSanitized(String scene, Exception e) {
        log.warn("{}连接测试失败: {}", scene, e.getMessage(), e);
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof BusinessException) {
                return new CheckResult(false, scene + "连接失败：" + t.getMessage(), null);
            }
        }
        return new CheckResult(false, scene + "连接失败：" + classifyFailure(e), null);
    }

    private static String classifyFailure(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof UnknownHostException) return "主机名无法解析，请检查地址";
            if (t instanceof SocketTimeoutException) return "连接超时，请检查网络与防火墙";
            if (t instanceof ConnectException) return "端口不通，请检查主机/端口与白名单";
            if (t instanceof SQLException se) {
                return classifySqlFailure(se);
            }
        }
        return "请检查配置（详见服务端日志）";
    }

    /** SQLException 细分：认证失败 / 库不存在 / 通用拒绝 //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 提取 */
    private static String classifySqlFailure(SQLException se) {
        String state = se.getSQLState();
        String msg = se.getMessage() == null ? "" : se.getMessage().toLowerCase();
        if ("28000".equals(state) || msg.contains("access denied")) {
            return "认证失败，请检查账号/口令与来源地址";
        }
        if (msg.contains("unknown database")) {
            return "数据库不存在，请检查库名";
        }
        return "数据库拒绝连接，请检查配置（详见服务端日志）";
    }
}
