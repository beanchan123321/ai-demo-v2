//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3077：volatile List 改 AtomicReference 原子发布（仍是不可变 List 整体换引，语义不变）
//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - SEC-018/N5 服务侧审计 IP 可信代理列表单一来源（静态持有器，由 ClientIpTrustedProxiesConfig 启动时装配）
package com.aidemo.common.util;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 服务侧客户端 IP 解析的<b>可信代理列表单一来源</b>。
 *
 * <p>配置项 {@code aidemo.security.client-ip.trusted-proxies}（逗号分隔 IP/CIDR，
 * 如 {@code 172.18.0.0/16,10.244.0.0/16,127.0.0.1}），由 {@link ClientIpTrustedProxiesConfig}
 * 在启动时写入本类；未配置或未装配（纯单测环境）时使用内置缺省：
 * <b>loopback + RFC1918 私网 + 169.254.0.0/16 链路本地</b>——与现有部署形态
 * （网关/前置代理均在私网）兼容，同时阻止公网直连方伪造 XFF。</p>
 *
 * <p>语义说明：可信代理=「可以替我们改写 XFF 的基础设施」。只有从可信代理直接连入时，
 * 才继续沿 XFF 向左遍历；否则一律取 TCP 对端地址。</p>
 */
public final class ClientIpTrustedProxies {

    /** 缺省可信网段：loopback + RFC1918 + 169.254/16（属性未配置时的兜底） */
    public static final List<String> DEFAULT_TRUSTED = List.of(
            "127.0.0.0/8",       // IPv4 loopback
            "10.0.0.0/8",        // RFC1918
            "172.16.0.0/12",     // RFC1918
            "192.168.0.0/16",    // RFC1918
            "169.254.0.0/16"     // IPv4 link-local（K8s Pod 网卡兜底地址）
    );

    /** 原子发布的不可变列表引用（Sonar S3077：volatile 引用 + 可变集合语义不足以保证线程安全，改原子引用整体换值） */
    private static final AtomicReference<List<String>> CONFIGURED = new AtomicReference<>(null);

    private ClientIpTrustedProxies() {
    }

    /**
     * 由 {@link ClientIpTrustedProxiesConfig} 在启动时调用；传 null/空恢复缺省列表。
     */
    public static void configure(String commaSeparated) {
        if (commaSeparated == null || commaSeparated.isBlank()) {
            CONFIGURED.set(null);
            return;
        }
        CONFIGURED.set(List.of(commaSeparated.split(",")));
    }

    /**
     * 当前生效的可信代理列表（含缺省兜底）；永不为 null/空。
     */
    public static List<String> get() {
        List<String> value = CONFIGURED.get();
        return value != null && !value.isEmpty() ? value : DEFAULT_TRUSTED;
    }

    /** 是否使用的是缺省兜底列表（供启动日志判断提示） */
    public static boolean isDefault() {
        List<String> value = CONFIGURED.get();
        return value == null || value.isEmpty();
    }
}
