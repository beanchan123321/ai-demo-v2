package com.aidemo.gateway.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.validation.annotation.Validated;

import java.util.List;

/**
 * 网关鉴权配置 - 从 Nacos 读取，支持热更新。
 *
 * <p>热更新由 {@link NacosConfigHotRefresher} 直接订阅 Nacos 后重绑定实现。
 * 这里刻意不加 {@code @RefreshScope}：{@code spring.config.import} 模式下 Spring 的
 * RefreshEvent 携带空变更键，却仍会执行 {@code refreshAll()}，把本类销毁重建并
 * 从旧 Environment 取值，反而覆盖掉已经重绑定的新值（2026-12-06 实测）。
 */
// S9438 局部抑制：@Data 生成 setter 供 Spring 属性绑定与 @RefreshScope 刷新，字段构造后仍会被赋值，
// 加 final 会破坏绑定；Sonar 未识别 Lombok 生成方法。
@SuppressWarnings("java:S9438")
@Data
@Validated
@Configuration
@ConfigurationProperties(prefix = "gateway.auth")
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
            // @AI-GEN:2026-11-24 [FIX] by [Codex] ADV-129 登录页页脚需读公开系统配置，匿名可访问
            "/api/admin/config/public",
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
