//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB（P2 配置校验：类加 @Validated，本类暂无数值字段）
//@AI-GEN:2026-10-23 [MOD] by [GLM] CHB
package com.aidemo.gateway.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.cloud.context.config.annotation.RefreshScope;
import org.springframework.context.annotation.Configuration;
import org.springframework.validation.annotation.Validated;

import java.util.List;

/**
 * 网关鉴权配置 - 从 Nacos 读取，支持热更新
 */
@Data
@Validated
@Configuration
@ConfigurationProperties(prefix = "gateway.auth")
@RefreshScope
public class AuthProperties {

    /**
     * 白名单路径列表，匹配的路径不需要 token 即可访问
     */
    // 【等保2.0】代码内兜底白名单与 Nacos 配置保持最小集：
    // 登录/登出 + 网关内部鉴权调用 + 健康检查。API 文档、内部调试端点一律不进白名单。
    // /api/auth/check 不在白名单：网关 AuthFilter 经服务发现直连 admin-auth（不过路由），
    // 对外开放 check 只会被匿名调用刷 RocketMQ 审计。
    private List<String> whitelistPaths = List.of(
            "/api/admin/user/login",
            "/api/admin/user/logout",
            "/api/admin/user/captcha",
            "/api/auth/health",
            "/api/auth/refresh",
            "/favicon.ico"
    );

    /**
     * 认证服务兜底 URL（当 Nacos 服务发现不可用时使用）
 * 与 admin-auth 的 server.port / K8s Service 端口保持一致（8084）
     */
    private String authServiceUrl = "http://localhost:8084";

    /**
     * 可信前置代理 IP 列表（LB/Ingress）。
     * 仅当请求直连地址在列表内时才信任其携带的 X-Forwarded-For，
     * 否则一律使用 TCP remoteAddress——防止客户端伪造 XFF 绕过限流/污染审计 IP。
     */
    private List<String> trustedProxies = List.of();
}