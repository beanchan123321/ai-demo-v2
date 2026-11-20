//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - SEC-018/N5 启动时把 aidemo.security.client-ip.trusted-proxies 装配进 ClientIpTrustedProxies 静态持有器
package com.aidemo.common.util;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Configuration;

/**
 * 把 {@code aidemo.security.client-ip.trusted-proxies} 收敛到
 * {@link ClientIpTrustedProxies} 单一来源（与 InternalAuthTokenConfig 同一模式）。
 *
 * <p>仅 Servlet 环境装配（WebFlux 网关有自己的 ClientIpUtil + gateway.auth.trusted-proxies，
 * 不走本配置）；服务侧 {@link ServletRequestUtil#resolveClientIp} 一律经静态持有器读取，
 * 保证 OperationLogAspect / GlobalExceptionHandler 等静态调用点与测试拿到的口径一致。</p>
 */
@Slf4j
@Configuration
@ConditionalOnClass(name = "jakarta.servlet.http.HttpServletRequest")
public class ClientIpTrustedProxiesConfig {

    private final String trustedProxies;

    public ClientIpTrustedProxiesConfig(
            @Value("${aidemo.security.client-ip.trusted-proxies:}") String trustedProxies) {
        this.trustedProxies = trustedProxies;
    }

    @PostConstruct
    public void init() {
        ClientIpTrustedProxies.configure(trustedProxies);
        if (ClientIpTrustedProxies.isDefault()) {
            log.info("[ClientIp] 未配置 aidemo.security.client-ip.trusted-proxies，"
                    + "审计客户端 IP 解析使用缺省可信网段（loopback+RFC1918+169.254/16）");
        } else {
            log.info("[ClientIp] 审计客户端 IP 可信代理列表已生效: {}", trustedProxies.trim());
        }
    }
}
