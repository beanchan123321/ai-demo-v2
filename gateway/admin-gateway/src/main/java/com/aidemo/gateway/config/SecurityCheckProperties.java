package com.aidemo.gateway.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.validation.annotation.Validated;

import java.util.List;

/**
 * 安全检查过滤器配置 - 从 Nacos 读取，支持热更新。
 *
 * <p>热更新由 {@link NacosConfigHotRefresher} 重绑定实现；不加 {@code @RefreshScope}，
 * 原因见 {@link AuthProperties} 类注释（Spring 的空刷新会覆盖已重绑定的值）。
 */
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S3052 冗余布尔默认值移除（boolean 字段默认 false，行为不变）；
// S9438 经核对为 @ConfigurationProperties + @Data setter 绑定类，加 final 会破坏 Nacos 属性绑定，不适用跳过
@SuppressWarnings("java:S9438")
@Data
@Validated
@Configuration
@ConfigurationProperties(prefix = "gateway.security-check")
public class SecurityCheckProperties {

    /**
     * BI body 检测白名单路径前缀：命中的请求跳过 XSS body 检测。
     * 适用场景：panelData/快照含合法 base64 图片、SQL 类型数据集含合法 SQL——
     * 这类内容对 XSS 正则（on\w+= 等模式）误报率高，由后端专项校验兜底。
     * Nacos 未配置时使用以下默认值。
     */
    private List<String> bypassPaths = List.of(
            "/api/bi/dataset/",
            "/api/bi/chart/",
            "/api/bi/panel/",
            "/api/warehouse/dataset/"
    );

    /**
     * Agent 对话/续跑路径前缀：允许用户粘贴代码/SQL/XML/堆栈，跳过通用正则 XSS 误杀，
     * 改为严格 JSON 结构与大小上限校验（内容安全由后端 GuardrailService 兜底）。
     */
    private List<String> agentJsonPaths = List.of(
            "/api/agent/runs/stream",
            "/api/agent/runs/approve/stream",
            "/api/agent/runs/"
    );

    /** Agent 对话请求体大小上限（默认 256KB） */
    private int agentMaxBodyBytes = 256 * 1024;

    /**
     * 是否放行 Origin/Referer 为字面量 {@code "null"} 或解析不出主机的写请求
     * （沙箱 iframe、跨源重定向、file:// 页面等浏览器行为会发 {@code Origin: null}）。
     *
     * <p>默认 {@code false}：视为跨站拒绝（fail-closed，修复旧实现"直接跳过校验"的放行面）。
     * 历史行为等同 {@code true}；如确有合法内嵌空源场景，运维可显式置 {@code true} 回退。
     * 由 {@link NacosConfigHotRefresher} 在 Nacos 变更时重绑定，无需重启。
     */
    private boolean allowNullOrigin;
}
