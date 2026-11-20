//@AI-GEN:2026-11-06 [NEW] by [GLM] CHB 客户端真实IP解析：trusted-proxies 支持 CIDR 网段，命中才信任 XFF/X-Real-IP
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 与 common ServletRequestUtil/IpCidr 口径对齐（COD-LOG-IP）：XFF 改自右向左 trusted-walk，不再取最左段；CIDR 匹配复用 common IpCidr；InetAddress null 守卫
package com.aidemo.gateway.filter;

import com.aidemo.common.util.IpCidr;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequest;

import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;

/**
 * 客户端真实 IP 解析工具（限流 Key 与访问审计共用）。
 * 网关是边缘入口，XFF/X-Real-IP 可被客户端任意伪造：仅当 TCP 直连地址命中
 * trusted-proxies（精确 IP 或 IPv4 CIDR 网段，如前置 nginx/njet 所在 docker 网段）时，
 * 才沿转发链解析；否则一律用 TCP remoteAddress。
 *
 * <p>【2026-11-15 FIX】与 common {@code ServletRequestUtil.resolveClientIp} 同口径：
 * <ul>
 *   <li>XFF 改为<b>自右向左 trusted-walk</b>（跳过全部可信代理，第一个不可信跳点即客户端），
 *       不再取最左段——旧实现取 XFF 首段，直连可信代理的调用方可在最左注入任意伪 IP
 *       （"1.1.1.1, 真实IP" 被记成 1.1.1.1）；</li>
 *   <li>CIDR 匹配复用 common {@code IpCidr}（非法条目一律不匹配，与全局配置同一实现）；</li>
 *   <li>{@code InetSocketAddress.getAddress()} 可能为 null（未解析地址），回退
 *       {@code getHostString()}，不得 NPE。</li>
 * </ul>
 * 结果仅用于限流键与审计展示，不可作为鉴权依据。
 */
public final class ClientIpUtil {

    private ClientIpUtil() {
    }

    /**
     * remoteIp 是否命中可信代理列表（委托 common IpCidr：精确 IP / IPv4 CIDR / IPv6 字面比较）
     */
    public static boolean isTrustedProxy(List<String> trustedProxies, String remoteIp) {
        return IpCidr.matches(trustedProxies, remoteIp);
    }

    /**
     * 解析客户端真实 IP：可信直连时沿 XFF 自右向左 trusted-walk → X-Real-IP 兜底，
     * 否则 TCP 对端地址。
     */
    public static String resolveClientIp(ServerHttpRequest request, List<String> trustedProxies) {
        String remote = remoteIp(request);
        if (!isTrustedProxy(trustedProxies, remote)) {
            // 直连方不是我们的代理：转发头是客户端随手可伪造的输入，绝不可采信
            return remote;
        }
        // 自右向左跳过可信代理；第一个不可信 IP 即客户端
        List<String> chain = forwardedChain(request.getHeaders());
        if (!chain.isEmpty()) {
            for (int i = chain.size() - 1; i >= 0; i--) {
                String hop = chain.get(i);
                if (!isTrustedProxy(trustedProxies, hop)) {
                    return hop;
                }
            }
            // 全部段可信（最左客户端本身也是代理）：保守回退 TCP 对端地址，不猜更左侧的链路
            return remote;
        }
        // 兼容 njet 只注入 X-Real-IP 的部署形态（同样仅在可信直连时采信）
        String realIp = firstForwarded(request.getHeaders().getFirst("X-Real-IP"));
        return realIp != null ? realIp : remote;
    }

    /**
     * TCP 对端地址。【2026-11-15 FIX】未解析的 {@link InetSocketAddress#getAddress()}
     * 可能为 null（unix-socket / 未完成 DNS 解析等场景），回退 getHostString() 防止 NPE。
     */
    private static String remoteIp(ServerHttpRequest request) {
        InetSocketAddress remoteAddress = request.getRemoteAddress();
        if (remoteAddress == null) {
            return null;
        }
        if (remoteAddress.getAddress() != null) {
            return remoteAddress.getAddress().getHostAddress();
        }
        return remoteAddress.getHostString();
    }

    /**
     * 取转发链（XFF 优先，兼容 Proxy-Client-IP / WL-Proxy-Client-IP 旧头，与 common 口径一致），
     * 按出现顺序返回各段（已 trim，剔除空段与 unknown 占位）。
     */
    private static List<String> forwardedChain(HttpHeaders headers) {
        for (String header : new String[] {"X-Forwarded-For", "Proxy-Client-IP", "WL-Proxy-Client-IP"}) {
            List<String> hops = firstForwardedAll(headers.getFirst(header));
            if (!hops.isEmpty()) {
                return hops;
            }
        }
        return List.of();
    }

    /** XFF 可能是逗号链（client, proxy1, proxy2）：拆分、trim、剔除空段与 unknown 占位 */
    private static List<String> firstForwardedAll(String header) {
        List<String> hops = new ArrayList<>();
        if (header == null || header.isBlank() || "unknown".equalsIgnoreCase(header.trim())) {
            return hops;
        }
        for (String part : header.split(",")) {
            String hop = part.trim();
            if (!hop.isEmpty() && !"unknown".equalsIgnoreCase(hop)) {
                hops.add(hop);
            }
        }
        return hops;
    }

    /** 单值转发头（X-Real-IP）清洗：空/unknown 占位返回 null */
    private static String firstForwarded(String header) {
        List<String> hops = firstForwardedAll(header);
        return hops.isEmpty() ? null : hops.get(0);
    }
}
