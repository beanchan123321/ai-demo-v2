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
 * <p>与 common {@code ServletRequestUtil.resolveClientIp} 同口径：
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
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S1142 返回收敛（resolveClientIp 主体抽 trustedWalk(...)） / S1774 三元拆解
public final class ClientIpUtil {

    private ClientIpUtil() {
    }

    /**
     * remoteIp 是否命中可信代理列表（委托 common IpCidr：精确 IP / IPv4 CIDR / IPv6 字面比较）
     *
     * @param trustedProxies 可信代理列表（精确 IP 或 CIDR 网段）
     * @param remoteIp       TCP 对端 IP
     * @return true=命中可信代理
     */
    public static boolean isTrustedProxy(List<String> trustedProxies, String remoteIp) {
        return IpCidr.matches(trustedProxies, remoteIp);
    }

    /**
     * 解析客户端真实 IP：可信直连时沿 XFF 自右向左 trusted-walk → X-Real-IP 兜底，
     * 否则 TCP 对端地址。
     *
     * @param request        当前 HTTP 请求
     * @param trustedProxies 可信代理列表
     * @return 解析出的客户端 IP
     */
    public static String resolveClientIp(ServerHttpRequest request, List<String> trustedProxies) {
        String remote = remoteIp(request);
        String resolved = remote;
        if (isTrustedProxy(trustedProxies, remote)) {
            List<String> chain = forwardedChain(request.getHeaders());
            if (!chain.isEmpty()) {
                resolved = trustedWalk(chain, trustedProxies, remote);
            } else {
                // 兼容 njet 只注入 X-Real-IP 的部署形态（同样仅在可信直连时采信）
                String realIp = firstForwarded(request.getHeaders().getFirst("X-Real-IP"));
                if (realIp != null) {
                    resolved = realIp;
                }
            }
        }
        return resolved;
    }

    /**
     * 转发链自右向左 trusted-walk：返回第一个不可信跳点即客户端；
     * 全部段可信（最左客户端本身也是代理）时保守回退 TCP 对端地址 fallback，
     * 不猜更左侧的链路。
     *
     * @param chain          转发链各段（出现顺序）
     * @param trustedProxies 可信代理列表
     * @param fallback       全链可信时的回退地址（TCP 对端）
     * @return 第一个不可信跳点；全链可信返回 fallback
     */
    private static String trustedWalk(List<String> chain, List<String> trustedProxies, String fallback) {
        // 自右向左跳过可信代理；第一个不可信 IP 即客户端
        for (int i = chain.size() - 1; i >= 0; i--) {
            String hop = chain.get(i);
            if (!isTrustedProxy(trustedProxies, hop)) {
                return hop;
            }
        }
        return fallback;
    }

    /**
     * TCP 对端地址。未解析的 {@link InetSocketAddress#getAddress()}
     * 可能为 null（unix-socket / 未完成 DNS 解析等场景），回退 getHostString() 防止 NPE。
     *
     * @param request 当前 HTTP 请求
     * @return TCP 对端 IP；无对端地址时返回 null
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
     *
     * @param headers HTTP 头
     * @return 转发链各段（出现顺序）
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

    /**
     * XFF 可能是逗号链（client, proxy1, proxy2）：拆分、trim、剔除空段与 unknown 占位
     *
     * @param header 原始转发头值
     * @return 清洗后的转发链
     */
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

    /**
     * 单值转发头（X-Real-IP）清洗：空/unknown 占位返回 null
     *
     * @param header 原始头值
     * @return 清洗后的单值；无效返回 null
     */
    private static String firstForwarded(String header) {
        List<String> hops = firstForwardedAll(header);
        if (hops.isEmpty()) {
            return null;
        }
        return hops.get(0);
    }
}
