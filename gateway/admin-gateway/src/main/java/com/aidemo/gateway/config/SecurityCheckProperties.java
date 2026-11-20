//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB（P2 配置校验：类加 @Validated，本类暂无数值字段）
//@AI-GEN:2026-10-22 [NEW] by [GLM] CHB
//@AI-GEN:2026-11-15 [MOD] by [GLM] CHB 新增 allow-null-origin：Origin/Referer 字面量 "null" 源默认拒绝（fail-closed），运维可显式放行（与 SecurityCheckFilter 2026-11-15 CSRF 修复配套）
package com.aidemo.gateway.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.cloud.context.config.annotation.RefreshScope;
import org.springframework.context.annotation.Configuration;
import org.springframework.validation.annotation.Validated;

import java.util.List;

/**
 * 安全检查过滤器配置 - 从 Nacos 读取，支持热更新
 */
@Data
@Validated
@Configuration
@ConfigurationProperties(prefix = "gateway.security-check")
@RefreshScope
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
     * 是否放行 Origin/Referer 为字面量 {@code "null"} 或解析不出主机的写请求
     * （沙箱 iframe、跨源重定向、file:// 页面等浏览器行为会发 {@code Origin: null}）。
     *
     * <p>默认 {@code false}：视为跨站拒绝（fail-closed，修复旧实现"直接跳过校验"的放行面）。
     * 历史行为等同 {@code true}；如确有合法内嵌空源场景，运维可显式置 {@code true} 回退。
     * 注意 {@code @ConfigurationProperties} 热更新不可靠，改动后需重启网关生效。
     */
    private boolean allowNullOrigin = false;
}
