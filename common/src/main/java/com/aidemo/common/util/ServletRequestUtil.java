package com.aidemo.common.util;

import com.aidemo.common.auth.InternalAuthToken;
import com.aidemo.common.exception.BusinessException;
import jakarta.servlet.http.HttpServletRequest;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Locale;
import java.util.List;
import java.util.logging.Logger;

/**
 * 日志埋点用的请求解析工具：操作人身份头与客户端 IP。
 *
 * <p>【等保2.0】身份头不再无条件信任：网关在注入 {@code X-User-Id} 的同时会写入
 * {@code X-User-Ts} 与 {@code X-User-Sig}（HMAC-SHA256(userId:ts, 内部令牌)）。
 * 本类校验签名与时间窗后才采信身份，否则返回 null——服务端口一旦被内网直连，
 * 伪造的 X-User-Id 不会进入审计记录，避免「日志伪造」与越权归属。
 *
 * <p><b>B2-A1 改造</b>：令牌改由 {@link InternalAuthToken} 单一来源读取（与内部鉴权过滤器同源），
 * 不再直接读 {@code System.getenv}。改造前当 Spring 配置覆盖了环境变量时，两边读到的值不一致，
 * 校验会被静默跳过（fail-open）。
 *
 * <p><b>fail-closed</b>：令牌未配置且未显式关闭内部鉴权时，一律判定不可信；
 * 仅当运维显式设置 {@code aidemo.internal-auth.enabled=false} 时才按本地调试放行。
 */
public final class ServletRequestUtil {

    private static final Logger LOG = Logger.getLogger(ServletRequestUtil.class.getName());

    private static final String USER_ID_HEADER = "X-User-Id";
    private static final String OPERATOR_ID_HEADER = "X-Operator-Id";
    private static final String SIG_HEADER = "X-User-Sig";
    private static final String TS_HEADER = "X-User-Ts";
    private static final String TENANT_ID_HEADER = "X-Tenant-Id";
    private static final String TENANT_SIG_HEADER = "X-Tenant-Sig";

    /** 签名有效期：与网关时钟偏差容忍 5 分钟 */
    private static final long MAX_SKEW_SECONDS = 300L;

    /** X-Request-Id 审计截断上限（与 admin-log 三张日志表 request_id 列宽一致） */
    private static final int REQUEST_ID_MAX = 64;
    /** Unix 秒级时间戳的毫秒转秒除数 */
    private static final int MILLIS_PER_SECOND = 1000;
    /** 客户端 IP 透传头（XFF 优先，兼容旧网关头） */
    private static final String HEADER_XFF = "X-Forwarded-For";
    private static final String HEADER_PROXY_CLIENT_IP = "Proxy-Client-IP";
    private static final String HEADER_WL_PROXY_CLIENT_IP = "WL-Proxy-Client-IP";
    private static final String UNKNOWN_PLACEHOLDER = "unknown";

    private ServletRequestUtil() {
    }

    /**
     * 身份头守卫使用：请求是否可以作为「身份可信」或「未声明身份」继续放行。
     *
     * @return 未携带身份头（匿名，交由业务侧按登录态处理）或签名校验通过时 true；否则 false
     */
    public static boolean identityHeadersTrusted(HttpServletRequest request) {
        if (request == null) {
            return true;
        }
        String operatorId = request.getHeader(OPERATOR_ID_HEADER);
        String userId = request.getHeader(USER_ID_HEADER);
        boolean hasOperator = operatorId != null && !operatorId.isBlank();
        boolean hasUser = userId != null && !userId.isBlank();
        if (!hasOperator && !hasUser) {
            return true; // 未声明身份，无需校验签名
        }
        String subject;
        if (hasOperator) {
            subject = operatorId;
        } else {
            subject = userId;
        }
        return isTrusted(request, subject);
    }

    /**
     * 解析操作人 ID：优先 X-Operator-Id，兼容网关统一身份头 X-User-Id。
     * 签名校验不通过时返回 null（宁可丢失归属，也不记录伪造身份）。
     */
    public static Long getOperatorId(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String operatorId = request.getHeader(OPERATOR_ID_HEADER);
        if (operatorId == null || operatorId.isBlank()) {
            operatorId = request.getHeader(USER_ID_HEADER);
        }
        if (operatorId == null || operatorId.isBlank()) {
            return null;
        }
        if (!isTrusted(request, operatorId)) {
            LOG.warning("[ServletRequestUtil] 身份头签名校验失败，忽略该身份：path="
                    + request.getRequestURI());
            return null;
        }
        try {
            return Long.parseLong(operatorId);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 解析操作人用户名（网关透传的 X-Operator-Name 头）；同样要求签名可信。
     */
    public static String getOperatorName(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String name = request.getHeader("X-Operator-Name");
        if (name == null || name.isBlank()) {
            return null;
        }
        String userId = request.getHeader(USER_ID_HEADER);
        if (userId == null || userId.isBlank()) {
            userId = request.getHeader(OPERATOR_ID_HEADER);
        }
        if (userId != null && !userId.isBlank() && !isTrusted(request, userId)) {
            return null;
        }
        return name;
    }

    /** 校验网关签名与时间窗 */
    private static boolean isTrusted(HttpServletRequest request, String userId) {
        return isSignatureValid(request, userId + ":" + trimHeader(request, TS_HEADER),
                request.getHeader(SIG_HEADER));
    }

    /**
     * 解析并验签租户 ID（防内网直连篡改 X-Tenant-Id 越权）：
     * 未传时返回 defaultTenantId；显式传入时校验正整数与 X-Tenant-Sig（HMAC-SHA256(userId:tenantId:ts, internalToken)）。
     */
    public static long getTrustedTenantId(HttpServletRequest request, long defaultTenantId) {
        if (request == null) {
            return defaultTenantId;
        }
        String rawTenant = request.getHeader(TENANT_ID_HEADER);
        if (rawTenant == null || rawTenant.isBlank()) {
            return defaultTenantId;
        }
        long tenantId;
        try {
            tenantId = Long.parseLong(rawTenant.trim());
        } catch (NumberFormatException e) {
            throw new BusinessException(400, "X-Tenant-Id 非法");
        }
        if (tenantId <= 0) {
            throw new BusinessException(400, "X-Tenant-Id 非法");
        }
        if (InternalAuthToken.isExplicitlyDisabled()) {
            return tenantId;
        }
        String subject = resolveSubject(request);
        if (subject == null) {
            throw new BusinessException(401, "租户身份签名无效");
        }
        String ts = trimHeader(request, TS_HEADER);
        String payload = subject + ":" + tenantId + ":" + ts;
        if (!isSignatureValid(request, payload, request.getHeader(TENANT_SIG_HEADER))) {
            throw new BusinessException(401, "租户身份签名无效");
        }
        return tenantId;
    }

    /** 计算租户身份签名：HMAC-SHA256(userId + ":" + tenantId + ":" + ts, internalToken) */
    public static String signTenant(String internalToken, String userId, String tenantId, String ts) {
        if (internalToken == null || internalToken.isBlank()) {
            return "";
        }
        return hmacHex(userId + ":" + tenantId + ":" + ts, internalToken);
    }

    private static String resolveSubject(HttpServletRequest request) {
        String operatorId = request.getHeader(OPERATOR_ID_HEADER);
        if (operatorId != null && !operatorId.isBlank()) {
            return operatorId.trim();
        }
        String userId = request.getHeader(USER_ID_HEADER);
        return userId != null && !userId.isBlank() ? userId.trim() : null;
    }

    private static String trimHeader(HttpServletRequest request, String name) {
        String val = request.getHeader(name);
        return val == null ? "" : val.trim();
    }

    private static boolean isSignatureValid(HttpServletRequest request, String payload, String sig) {
        if (InternalAuthToken.isExplicitlyDisabled()) {
            return true;
        }
        String token = InternalAuthToken.get();
        if (token.isEmpty()) {
            LOG.warning("[ServletRequestUtil] 内部令牌未配置，拒绝采信身份头：path="
                    + request.getRequestURI());
            return false;
        }
        String ts = request.getHeader(TS_HEADER);
        if (ts == null || sig == null || sig.isBlank()) {
            return false;
        }
        long timestamp;
        try {
            timestamp = Long.parseLong(ts.trim());
        } catch (NumberFormatException e) {
            return false;
        }
        long now = System.currentTimeMillis() / MILLIS_PER_SECOND;
        if (Math.abs(now - timestamp) > MAX_SKEW_SECONDS) {
            return false;
        }
        String expected = hmacHex(payload, token);
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                sig.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
    }

    private static String hmacHex(String data, String key) {
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(
                    key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return java.util.HexFormat.of().formatHex(
                    mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            LOG.warning("[ServletRequestUtil] 计算签名失败：" + e.getMessage());
            return "";
        }
    }

    /**
     * 解析客户端真实 IP（SEC-018/N5 可信代理门控版）：
     * 只有 TCP 直连地址命中可信代理列表（{@link ClientIpTrustedProxies}，属性
     * {@code aidemo.security.client-ip.trusted-proxies}，缺省 loopback+RFC1918+169.254/16）时
     * 才沿 XFF 自右向左做 trusted-walk；否则 XFF 一律视为客户端可伪造输入，
     * 直接返回 getRemoteAddr()。
     *
     * <p>trusted-walk 算法：从 XFF 最右段往左跳过全部可信代理，第一个不可信 IP 即客户端 IP；
     * 全部段可信（或 XFF 缺失）时回退 getRemoteAddr()。旧实现「无门控取 XFF 首段」
     * 允许任意直连方伪造审计 IP（伪 XFF "1.1.1.1, 真实IP" 会被记成 1.1.1.1），
     * 本方法从语义上封死该伪造面。</p>
     *
     * <p>注意：结果仅用于审计/日志展示，不可作为鉴权或限流依据。</p>
     */
    public static String getClientIp(HttpServletRequest request) {
        return resolveClientIp(request);
    }

    /** @see #getClientIp(HttpServletRequest)（使用全局配置的可信代理列表） */
    public static String resolveClientIp(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        List<String> trustedProxies = ClientIpTrustedProxies.get();
        return resolveClientIp(request, trustedProxies);
    }

    /**
     * 可信代理遍历核心逻辑（trustedProxies 显式传入，便于单测与未来 DI 化）。
     */
    public static String resolveClientIp(HttpServletRequest request, List<String> trustedProxies) {
        String remoteAddr = request.getRemoteAddr();
        // 直连方不是我们的代理：XFF 是客户端随手可伪造的头，绝不可采信
        if (!IpCidr.matches(trustedProxies, remoteAddr)) {
            return remoteAddr;
        }
        List<String> chain = forwardedChain(request);
        String result = remoteAddr;
        if (!chain.isEmpty()) {
            // 自右向左跳过可信代理；第一个不可信 IP 即客户端
            for (int i = chain.size() - 1; i >= 0; i--) {
                String hop = chain.get(i);
                if (!IpCidr.matches(trustedProxies, hop)) {
                    result = hop;
                    break;
                }
            }
        }
        // 全部段可信（最左客户端本身也是代理）：保守回退 TCP 对端地址，不猜更左侧的链路
        return result;
    }

    /**
     * 取转发链（XFF 优先，兼容 Proxy-Client-IP / WL-Proxy-Client-IP 旧头），
     * 按出现顺序返回各段（已 trim，剔除空段与 unknown 占位）。
     */
    private static List<String> forwardedChain(HttpServletRequest request) {
        for (String header : new String[] {HEADER_XFF, HEADER_PROXY_CLIENT_IP, HEADER_WL_PROXY_CLIENT_IP}) {
            String value = request.getHeader(header);
            if (value != null && !value.isBlank() && !UNKNOWN_PLACEHOLDER.equalsIgnoreCase(value.trim())) {
                List<String> hops = parseForwardedHops(value);
                if (!hops.isEmpty()) {
                    return hops;
                }
            }
        }
        return List.of();
    }

    /** S134 拆分辅助：按逗号拆分转发链，剔除空段与 unknown 占位段。 // by [GLM] CHB */
    private static List<String> parseForwardedHops(String value) {
        List<String> hops = new ArrayList<>();
        for (String part : value.split(",")) {
            String hop = part.trim();
            // unknown 占位段（部分代理会把不可定位的跳点写成 unknown）不参与解析
            if (!hop.isEmpty() && !UNKNOWN_PLACEHOLDER.equalsIgnoreCase(hop)) {
                hops.add(hop);
            }
        }
        return hops;
    }

    /**
     * 解析请求追踪 ID（SEC-018/N5）：取网关透传的 X-Request-Id 头，
     * 截断到 64 字符（与审计表 request_id 列宽一致）；缺失返回 null。
     */
    public static String getRequestId(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String requestId = request.getHeader("X-Request-Id");
        if (requestId == null || requestId.isBlank()) {
            return null;
        }
        String trimmed = requestId.trim();
        if (trimmed.length() > REQUEST_ID_MAX) {
            return trimmed.substring(0, REQUEST_ID_MAX);
        }
        return trimmed;
    }
}
