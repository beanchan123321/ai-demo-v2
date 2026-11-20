//@AI-GEN:2026-10-30 [NEW] by [GLM] 等保2.0 B2-A1 内部令牌单源化
package com.aidemo.common.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * 服务间内部令牌的<b>唯一来源</b>。
 *
 * <p>改造前存在三处独立读取：{@code InternalAuthFilterConfig} 用 {@code @Value} 读 Spring 配置、
 * {@code ServletRequestUtil} 用 {@code System.getenv} 读环境变量、{@code McpTaskDispatcher}
 * 读 {@code aidemo.mcp.internal-token}。三者在「Spring 配置可覆盖环境变量」的场景下会分叉——
 * 一端校验通过、另一端判定为空而<b>静默跳过</b>校验（fail-open）。
 *
 * <p>现在统一由 {@link InternalAuthTokenConfig} 在启动时从 {@code Environment} 解析
 * {@code aidemo.internal-token}（Spring 宽松绑定：环境变量 {@code AIDEMO_INTERNAL_TOKEN} 同样命中），
 * 写入本类静态持有器，其他组件一律经本类读取。
 *
 * <p><b>语义（fail-closed）</b>：
 * <ul>
 *   <li>{@link #isConfigured()} 为 false 且未显式关闭内部鉴权 → 一律不信任，调用方必须拒绝；</li>
 *   <li>仅当运维显式设置 {@code aidemo.internal-auth.enabled=false}（本地单服务调试）时，
 *       {@link #isExplicitlyDisabled()} 为 true，才允许退化为旧的信任行为，并在启动日志 WARN。</li>
 * </ul>
 */
public final class InternalAuthToken {

    private static volatile String token = "";
    private static volatile boolean explicitlyDisabled = false;

    private InternalAuthToken() {
    }

    /**
     * 由 {@link InternalAuthTokenConfig} 在启动时调用。
     *
     * @param value 令牌明文，可为空
     * @param authExplicitlyDisabled 是否显式关闭了内部鉴权
     */
    public static void configure(String value, boolean authExplicitlyDisabled) {
        token = value == null ? "" : value.trim();
        explicitlyDisabled = authExplicitlyDisabled;
    }

    /** 是否已配置非空令牌 */
    public static boolean isConfigured() {
        return !token.isEmpty();
    }

    /** 是否由运维显式关闭内部鉴权（仅本地调试） */
    public static boolean isExplicitlyDisabled() {
        return explicitlyDisabled;
    }

    /** 令牌明文；未配置返回空串 */
    public static String get() {
        return token;
    }

    /**
     * 是否可以信任调用方身份：已配置令牌，或运维显式关闭了内部鉴权。
     * 未配置且未显式关闭 → false（fail-closed）。
     */
    public static boolean trustEnabled() {
        return isConfigured() || explicitlyDisabled;
    }

    /** 定长比较，避免令牌比对产生时序侧信道 */
    public static boolean matches(String candidate) {
        if (!isConfigured() || candidate == null) {
            return false;
        }
        return MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8),
                candidate.trim().getBytes(StandardCharsets.UTF_8));
    }
}
