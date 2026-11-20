//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3626/S135：删除冗余 continue（空分支留注释，语义不变）
package com.aidemo.api.auth.support;

import com.aidemo.api.auth.config.ClientIpProperties;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;

/**
 * N16 客户端来源 IP 解析（可信代理门控）。
 *
 * <p>决策规则：
 * <ul>
 *   <li>直连对端 remoteAddr ∈ trusted-proxies（IPv4 CIDR / 精确 IP）且携带合法 X-Real-IP
 *       → 采信 X-Real-IP（网关 AuthFilter 转发的真实客户端 IP）；</li>
 *   <li>其余一切情况（直连 8083、对端不在可信网段、头缺失/unknown）→ 使用 remoteAddr，
 *       伪造头无效。</li>
 * </ul></p>
 *
 * <p>CIDR 匹配为简版实现：IPv4 按 int 位运算；IPv6/主机名仅支持精确匹配
 * （可信代理网段运维上均为内网 IPv4，IPv6 走精确地址即可）。</p>
 */
@Slf4j
@Component
public class TrustedClientIpResolver {

    private final ClientIpProperties properties;

    public TrustedClientIpResolver(ClientIpProperties properties) {
        this.properties = properties;
        // 启动可见性：内置默认可信列表包含全部 RFC1918（fail-open），生产应显式配置 //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB（N16）
        log.warn("[client-ip] admin-auth 可信代理使用内置默认列表（RFC1918 全放行，fail-open）。"
                + "生产环境请通过 Nacos 配置 aidemo.security.client-ip.trusted-proxies 显式收敛为网关/Pod 网段: {}",
                properties.getTrustedProxies());
    }

    /**
     * 解析客户端真实 IP（审计口径）。
     */
    public String resolve(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String peer = request.getRemoteAddr();
        String realIp = request.getHeader("X-Real-IP");
        boolean realIpUsable = realIp != null && !realIp.isBlank() && !"unknown".equalsIgnoreCase(realIp);
        if (realIpUsable && isTrustedProxy(peer)) {
            return realIp.contains(",") ? realIp.split(",")[0].trim() : realIp.trim();
        }
        if (realIpUsable) {
            log.debug("X-Real-IP 头因直连对端不可信被忽略: peer={}", peer);
        }
        return peer;
    }

    /**
     * 判断地址是否属于可信代理（供单测与诊断）。
     */
    public boolean isTrustedProxy(String address) {
        if (address == null || address.isBlank()) {
            return false;
        }
        String normalized = address.trim();
        List<String> trusted = properties.getTrustedProxies();
        if (trusted == null) {
            return false;
        }
        for (String entry : trusted) {
            //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S3776/S135：单条目匹配提取为 matchesTrustedEntry（消除循环内 continue）
            if (matchesTrustedEntry(normalized, entry)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 单条可信代理条目匹配：IPv4 CIDR 前缀匹配，否则精确匹配（IPv6 CIDR 不支持，仅精确匹配）。
     * //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S3776/S135：自 isTrustedProxy 提取，匹配语义不变。
     */
    private boolean matchesTrustedEntry(String normalized, String entry) {
        if (entry == null || entry.isBlank()) {
            return false;
        }
        String item = entry.trim();
        int slash = item.indexOf('/');
        if (slash > 0 && isIPv4(normalized)) {
            return matchesIpv4Cidr(normalized, item);
        }
        // IPv6 CIDR 不支持（简版）：含 "/" 的非 IPv4 条目不做精确匹配
        return !item.contains("/") && item.equalsIgnoreCase(normalized);
    }

    /** 简版 IPv4 CIDR 匹配：a.b.c.d/p */
    static boolean matchesIpv4Cidr(String address, String cidr) {
        int slash = cidr.indexOf('/');
        if (slash <= 0) {
            return false;
        }
        String base = cidr.substring(0, slash);
        int prefix;
        try {
            prefix = Integer.parseInt(cidr.substring(slash + 1));
        } catch (NumberFormatException e) {
            return false;
        }
        if (prefix < 0 || prefix > 32) {
            return false;
        }
        Long addrInt = ipv4ToInt(address);
        Long baseInt = ipv4ToInt(base);
        if (addrInt == null || baseInt == null) {
            return false;
        }
        if (prefix == 0) {
            return true;
        }
        long mask = (0xFFFFFFFFL << (32 - prefix)) & 0xFFFFFFFFL;
        return (addrInt & mask) == (baseInt & mask);
    }

    private static boolean isIPv4(String address) {
        return address.chars().filter(c -> c == '.').count() == 3;
    }

    private static Long ipv4ToInt(String address) {
        if (!isIPv4(address)) {
            return null;
        }
        try {
            InetAddress inet = InetAddress.getByName(address.trim());
            if (!(inet instanceof Inet4Address)) {
                return null;
            }
            byte[] bytes = inet.getAddress();
            return ((bytes[0] & 0xFFL) << 24) | ((bytes[1] & 0xFFL) << 16)
                    | ((bytes[2] & 0xFFL) << 8) | (bytes[3] & 0xFFL);
        } catch (UnknownHostException e) {
            return null;
        }
    }
}
