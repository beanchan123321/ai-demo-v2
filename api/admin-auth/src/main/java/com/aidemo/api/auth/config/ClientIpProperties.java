//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - N16 可信代理配置：X-Real-IP 仅在直连对端属于可信代理网段时采信（默认 loopback + RFC1918）
package com.aidemo.api.auth.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * N16 客户端来源 IP 可信代理配置（前缀 aidemo.security.client-ip）。
 *
 * <p>/check 原实现无条件信任 X-Real-IP 头：localgw/内网直连 8083 的调用方可伪造审计 IP。
 * 现仅当 TCP 直连对端（remoteAddr）属于可信代理网段时才采信 X-Real-IP，否则以 remoteAddr 为准。
 * 默认可信网段 = loopback + RFC1918（10/8、172.16/12、192.168/16）；
 * 生产 K8s 内网关→admin-auth 的调用对端为 Pod/宿主内网地址，天然命中。</p>
 */
@Data
@ConfigurationProperties(prefix = "aidemo.security.client-ip")
public class ClientIpProperties {

    /**
     * 可信代理列表：IPv4 CIDR（如 10.0.0.0/8）或精确 IP（IPv4/IPv6，如 ::1）。
     *
     * <p>内置默认值包含全部 RFC1918 网段（fail-open）：直连 8083 的内网调用方可伪造
     * X-Real-IP 审计 IP。生产/演示环境应通过 Nacos 显式配置为网关/Pod 网段；
     * 未显式配置时启动会打 WARN 提示（见 TrustedClientIpResolver）。</p>
     * //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB（P1安全：默认值保留兼容，但可见性 WARN 化，N16）
     */
    private List<String> trustedProxies = List.of(
            "127.0.0.1/32",
            "::1",
            "10.0.0.0/8",
            "172.16.0.0/12",
            "192.168.0.0/16");
}
