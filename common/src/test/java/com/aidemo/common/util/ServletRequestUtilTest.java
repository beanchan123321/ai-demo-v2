//@AI-GEN:2026-10-23 [NEW] by [GLM] CHB
//@AI-GEN:2026-10-30 [MOD] by [GLM] 等保2.0 B2-A1/B2-A3：内部令牌单源化 + 签名校验 + fail-closed
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB - SEC-018/N5 回归：resolveClientIp 可信代理门控 trusted-walk（伪造 XFF 场景）与 getRequestId 截断
package com.aidemo.common.util;

import com.aidemo.common.auth.InternalAuthToken;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ServletRequestUtil 单元测试：操作人身份头解析、签名校验与客户端 IP 解析
 */
@DisplayName("ServletRequestUtil 单元测试")
class ServletRequestUtilTest {

    private static final String TOKEN = "unit-test-internal-token";

    @BeforeEach
    void setUp() {
        InternalAuthToken.configure(TOKEN, false);
    }

    @AfterEach
    void tearDown() {
        InternalAuthToken.configure("", false);
    }

    @Test
    @DisplayName("getOperatorId 优先读 X-Operator-Id（签名正确）")
    void operatorIdPrefersOperatorHeader() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Operator-Id", "42");
        request.addHeader("X-User-Id", "99");
        sign(request, "42");
        assertEquals(42L, ServletRequestUtil.getOperatorId(request));
    }

    @Test
    @DisplayName("getOperatorId 缺省时回退网关统一身份头 X-User-Id")
    void operatorIdFallsBackToUserIdHeader() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-User-Id", "99");
        sign(request, "99");
        assertEquals(99L, ServletRequestUtil.getOperatorId(request));
    }

    @Test
    @DisplayName("伪造身份头：无签名 / 签名不匹配 / 时间戳过期 一律拒绝")
    void forgedIdentityIsRejected() {
        MockHttpServletRequest noSig = new MockHttpServletRequest();
        noSig.addHeader("X-User-Id", "1");
        assertNull(ServletRequestUtil.getOperatorId(noSig));
        assertFalse(ServletRequestUtil.identityHeadersTrusted(noSig));

        MockHttpServletRequest wrongSig = new MockHttpServletRequest();
        wrongSig.addHeader("X-User-Id", "1");
        wrongSig.addHeader("X-User-Ts", String.valueOf(System.currentTimeMillis() / 1000));
        wrongSig.addHeader("X-User-Sig", "deadbeef");
        assertNull(ServletRequestUtil.getOperatorId(wrongSig));

        MockHttpServletRequest expired = new MockHttpServletRequest();
        expired.addHeader("X-User-Id", "1");
        long old = System.currentTimeMillis() / 1000 - 3600;
        expired.addHeader("X-User-Ts", String.valueOf(old));
        expired.addHeader("X-User-Sig", hmac("1:" + old, TOKEN));
        assertNull(ServletRequestUtil.getOperatorId(expired));
    }

    @Test
    @DisplayName("未配置内部令牌时 fail-closed：不采信任何身份头")
    void missingTokenFailsClosed() {
        InternalAuthToken.configure("", false);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-User-Id", "1");
        sign(request, "1");
        assertNull(ServletRequestUtil.getOperatorId(request));
        assertFalse(ServletRequestUtil.identityHeadersTrusted(request));
        // 未携带身份头的匿名请求仍放行，由业务侧按登录态处理
        assertTrue(ServletRequestUtil.identityHeadersTrusted(new MockHttpServletRequest()));
    }

    @Test
    @DisplayName("显式关闭内部鉴权时退回本地调试行为")
    void explicitlyDisabledTrustsHeaders() {
        InternalAuthToken.configure("", true);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-User-Id", "7");
        assertEquals(7L, ServletRequestUtil.getOperatorId(request));
    }

    @Test
    @DisplayName("getOperatorId 非数字/空值返回 null 不抛异常")
    void operatorIdInvalidValueReturnsNull() {
        MockHttpServletRequest notNumber = new MockHttpServletRequest();
        notNumber.addHeader("X-Operator-Id", "abc");
        sign(notNumber, "abc");
        assertNull(ServletRequestUtil.getOperatorId(notNumber));

        MockHttpServletRequest blank = new MockHttpServletRequest();
        blank.addHeader("X-Operator-Id", "  ");
        blank.addHeader("X-User-Id", "");
        assertNull(ServletRequestUtil.getOperatorId(blank));

        assertNull(ServletRequestUtil.getOperatorId(null));
    }

    @Test
    @DisplayName("getOperatorName 读取 X-Operator-Name，空请求返回 null")
    void operatorName() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Operator-Name", "admin");
        request.addHeader("X-User-Id", "1");
        sign(request, "1");
        assertEquals("admin", ServletRequestUtil.getOperatorName(request));
        assertNull(ServletRequestUtil.getOperatorName(null));
    }

    @Test
    @DisplayName("getClientIp 多级代理 X-Forwarded-For 取第一个")
    void clientIpTakesFirstFromForwardedFor() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Forwarded-For", "1.2.3.4, 10.0.0.1");
        request.setRemoteAddr("10.0.0.1");
        assertEquals("1.2.3.4", ServletRequestUtil.getClientIp(request));
    }

    @Test
    @DisplayName("getClientIp 无代理头回退 remoteAddr，unknown 头被跳过")
    void clientIpFallsBackToRemoteAddr() {
        MockHttpServletRequest unknownProxy = new MockHttpServletRequest();
        unknownProxy.addHeader("X-Forwarded-For", "unknown");
        unknownProxy.setRemoteAddr("192.168.1.29");
        assertEquals("192.168.1.29", ServletRequestUtil.getClientIp(unknownProxy));

        MockHttpServletRequest direct = new MockHttpServletRequest();
        direct.setRemoteAddr("127.0.0.1");
        assertEquals("127.0.0.1", ServletRequestUtil.getClientIp(direct));

        assertNull(ServletRequestUtil.getClientIp(null));
    }

    @Test
    @DisplayName("SEC-018 伪造 XFF：经可信代理进入、伪造段 1.1.1.1 被忽略，记真实客户端 IP")
    void spoofedForwardedForIgnoredBehindTrustedProxy() {
        // 可信前置代理（remoteAddr=172.18.0.8）转发；外部攻击者直连代理时伪造了 XFF "1.1.1.1"，
        // 代理把攻击者真实 IP 追加在尾部 → 到达服务时 XFF = "1.1.1.1, 真实IP"
        MockHttpServletRequest spoofed = new MockHttpServletRequest();
        spoofed.addHeader("X-Forwarded-For", "1.1.1.1, 203.0.113.7");
        spoofed.setRemoteAddr("172.18.0.8");
        // 旧实现取首段=1.1.1.1（伪造成功）；trusted-walk 自右向左：203.0.113.7 不可信 → 客户端
        assertEquals("203.0.113.7", ServletRequestUtil.resolveClientIp(spoofed,
                List.of("172.18.0.0/16")));
    }

    @Test
    @DisplayName("SEC-018 直连（对端不可信）时 XFF 整体不可信，一律记 TCP 对端地址")
    void untrustedDirectPeerNeverTrustsForwardedFor() {
        MockHttpServletRequest direct = new MockHttpServletRequest();
        direct.addHeader("X-Forwarded-For", "1.1.1.1, 8.8.8.8");
        direct.setRemoteAddr("203.0.113.7");
        assertEquals("203.0.113.7", ServletRequestUtil.resolveClientIp(direct,
                List.of("10.244.0.0/16", "127.0.0.1")));
    }

    @Test
    @DisplayName("SEC-018 多级可信代理：逐级跳过可信段，直到第一个不可信客户端")
    void multiLevelTrustedProxyWalk() {
        MockHttpServletRequest multi = new MockHttpServletRequest();
        multi.addHeader("X-Forwarded-For", "198.51.100.9, 10.244.0.5, 10.244.0.6");
        multi.setRemoteAddr("10.244.0.7");
        assertEquals("198.51.100.9", ServletRequestUtil.resolveClientIp(multi,
                List.of("10.244.0.0/16")));
    }

    @Test
    @DisplayName("SEC-018 XFF 全部可信或缺失：回退 getRemoteAddr()")
    void allTrustedOrMissingChainFallsBackToRemoteAddr() {
        MockHttpServletRequest allTrusted = new MockHttpServletRequest();
        allTrusted.addHeader("X-Forwarded-For", "10.244.0.5, 10.244.0.6");
        allTrusted.setRemoteAddr("10.244.0.7");
        assertEquals("10.244.0.7", ServletRequestUtil.resolveClientIp(allTrusted,
                List.of("10.244.0.0/16")));

        MockHttpServletRequest noHeader = new MockHttpServletRequest();
        noHeader.setRemoteAddr("10.244.0.7");
        assertEquals("10.244.0.7", ServletRequestUtil.resolveClientIp(noHeader,
                List.of("10.244.0.0/16")));
    }

    @Test
    @DisplayName("SEC-018 缺省可信列表（loopback+RFC1918+169.254/16）生效于 getClientIp 委托路径")
    void defaultTrustedListAppliesViaGetClientIpDelegate() {
        MockHttpServletRequest behindNat = new MockHttpServletRequest();
        behindNat.addHeader("X-Forwarded-For", "1.1.1.1, 203.0.113.7");
        behindNat.setRemoteAddr("192.168.1.29");
        assertEquals("203.0.113.7", ServletRequestUtil.getClientIp(behindNat));

        // 公网直连：不信任 XFF
        MockHttpServletRequest publicDirect = new MockHttpServletRequest();
        publicDirect.addHeader("X-Forwarded-For", "1.1.1.1");
        publicDirect.setRemoteAddr("203.0.113.9");
        assertEquals("203.0.113.9", ServletRequestUtil.getClientIp(publicDirect));
    }

    @Test
    @DisplayName("SEC-018 IPv6/非法条目：按字面比较或不匹配，不抛异常")
    void ipv6AndMalformedEntriesAreConservative() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Forwarded-For", "203.0.113.7");
        request.setRemoteAddr("2001:db8::1");
        // 可信列表为 IPv6 字面量：remoteAddr 字面命中 → XFF 可信 → 客户端=203.0.113.7
        assertEquals("203.0.113.7", ServletRequestUtil.resolveClientIp(request,
                List.of("2001:db8::1")));
        // 可信列表含非法 CIDR（前缀越界/坏 octet）：视为不匹配 → 回退 remoteAddr
        MockHttpServletRequest bad = new MockHttpServletRequest();
        bad.addHeader("X-Forwarded-For", "1.1.1.1");
        bad.setRemoteAddr("172.18.0.8");
        assertEquals("172.18.0.8", ServletRequestUtil.resolveClientIp(bad,
                List.of("172.18.0.0/33", "999.1.1.1/8")));
    }

    @Test
    @DisplayName("getRequestId 读 X-Request-Id 并截断到 64 字符")
    void requestIdTruncatedToSixtyFour() {
        assertNull(ServletRequestUtil.getRequestId(null));

        MockHttpServletRequest none = new MockHttpServletRequest();
        none.addHeader("X-Request-Id", "  ");
        assertNull(ServletRequestUtil.getRequestId(none));

        MockHttpServletRequest normal = new MockHttpServletRequest();
        normal.addHeader("X-Request-Id", " abc-123 ");
        assertEquals("abc-123", ServletRequestUtil.getRequestId(normal));

        MockHttpServletRequest oversized = new MockHttpServletRequest();
        String longId = "x".repeat(100);
        oversized.addHeader("X-Request-Id", longId);
        assertEquals(64, ServletRequestUtil.getRequestId(oversized).length());
        assertEquals("x".repeat(64), ServletRequestUtil.getRequestId(oversized));
    }

    /** 按网关同样的算法为请求补签名 */
    private static void sign(MockHttpServletRequest request, String userId) {
        String ts = String.valueOf(System.currentTimeMillis() / 1000);
        request.addHeader("X-User-Ts", ts);
        request.addHeader("X-User-Sig", hmac(userId + ":" + ts, TOKEN));
    }

    private static String hmac(String data, String key) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
