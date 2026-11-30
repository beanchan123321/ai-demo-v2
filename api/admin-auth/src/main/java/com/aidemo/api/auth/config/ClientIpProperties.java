// N16 可信代理配置：X-Real-IP 仅在直连对端属于可信代理网段时采信（默认 loopback + RFC1918）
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
// S9438 局部抑制：@Data 生成 setter 供 Spring 属性绑定，字段构造后仍会被赋值，加 final 会破坏绑定；
// Sonar 未识别 Lombok 生成方法。
@SuppressWarnings("java:S9438")
@Data
@ConfigurationProperties(prefix = "aidemo.security.client-ip")
public class ClientIpProperties {

    /**
     * 可信代理列表：IPv4 CIDR（如 10.0.0.0/8）或精确 IP（IPv4/IPv6，如 ::1）。
     * 默认网段来源：{@code aidemo.security.client-ip.trusted-proxies} 属性未配置时的兜底值。
     *
     * <p>Sonar S1313 说明：以下 IP 均为<b>标准保留网段的 CIDR 文档化默认值</b>
     * （127.0.0.1/32 loopback、::1 IPv6 loopback、RFC1918 三个私网段），
     * 语义为"这些网段上的基础设施可采信 X-Real-IP 头"，不是任何服务端点。
     * 值源已经是外部化配置属性（ConfigurationProperties），此处 List.of() 仅是
     * 属性缺省时的 Java 侧兜底；若改为 yaml 注入需要额外条件装配判断，
     * 收益仅是消除 S1313 告警。按任务包口径标注 NEEDS-ACCEPT 保留。
     */
    @SuppressWarnings("java:S1313")
    private List<String> trustedProxies = List.of(
            "127.0.0.1/32",
            "::1",
            "10.0.0.0/8",
            "172.16.0.0/12",
            "192.168.0.0/16");
}
