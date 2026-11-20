//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - SEC-005 按钮级校验支撑类单测：无码 403、有码放行、身份头缺失/非法 403
//@AI-GEN:2026-11-15 [MOD] by [GLM] CHB - 2026-11-15 FIX 回归：操作人改走 ServletRequestUtil 网关签名校验口径（COD-AUTH-01）——有效签名放行、伪造/缺失/未配令牌一律 403
package com.aidemo.api.admin.support;

import com.aidemo.api.admin.service.TokenService;
import com.aidemo.common.auth.InternalAuthToken;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 【SEC-005】ButtonPermissionChecker 单元测试（2026-11-15 FIX 后：身份取自签名校验口径）。
 */
@ExtendWith(MockitoExtension.class)
class ButtonPermissionCheckerTest {

    private static final String TOKEN = "unit-test-internal-token";

    @Mock private TokenService tokenService;

    private ButtonPermissionChecker checker;

    @BeforeEach
    void setUp() {
        checker = new ButtonPermissionChecker(tokenService);
        InternalAuthToken.configure(TOKEN, false);
    }

    @AfterEach
    void tearDown() {
        InternalAuthToken.configure("", false);
    }

    /** 按网关同样的算法为请求补签名（HMAC-SHA256(userId:ts, 内部令牌)） */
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

    @Test
    @DisplayName("无该按钮权限码 → 403")
    void shouldRejectWithoutPermCode() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-User-Id", "2");
        sign(request, "2");
        when(tokenService.hasPermissionCode(2L, "user:delete")).thenReturn(false);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> checker.require(request, "user:delete"));
        assertEquals(403, ex.getCode());
        assertEquals("无该操作的按钮权限", ex.getMessage());
    }

    @Test
    @DisplayName("持有按钮权限码（网关签名通过）→ 放行并返回操作人 ID")
    void shouldPassWithPermCode() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-User-Id", "1");
        sign(request, "1");
        when(tokenService.hasPermissionCode(1L, "role-group:add")).thenReturn(true);

        assertEquals(1L, checker.require(request, "role-group:add"));
    }

    @Test
    @DisplayName("身份缺失/伪造/非法 → 403 且不触发权限查询")
    void shouldRejectWithoutTrustedIdentity() {
        // 无任何身份头（签名也无 → ServletRequestUtil 返回 null）
        BusinessException ex1 = assertThrows(BusinessException.class,
                () -> checker.require(new MockHttpServletRequest(), "user:delete"));
        // 原始 X-User-Id 伪造（无签名）→ 拒绝
        MockHttpServletRequest forged = new MockHttpServletRequest();
        forged.addHeader("X-User-Id", "1");
        BusinessException ex2 = assertThrows(BusinessException.class,
                () -> checker.require(forged, "user:delete"));
        // 签名不匹配 → 拒绝
        MockHttpServletRequest wrongSig = new MockHttpServletRequest();
        wrongSig.addHeader("X-User-Id", "1");
        wrongSig.addHeader("X-User-Ts", String.valueOf(System.currentTimeMillis() / 1000));
        wrongSig.addHeader("X-User-Sig", "deadbeef");
        BusinessException ex3 = assertThrows(BusinessException.class,
                () -> checker.require(wrongSig, "user:delete"));

        assertEquals(403, ex1.getCode());
        assertEquals(403, ex2.getCode());
        assertEquals(403, ex3.getCode());
        verifyNoInteractions(tokenService);
    }

    @Test
    @DisplayName("内部令牌未配置且未显式关闭调试 → fail-closed 403（不采信任何身份头）")
    void shouldFailClosedWhenInternalTokenMissing() {
        InternalAuthToken.configure("", false);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-User-Id", "1");
        sign(request, "1");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> checker.require(request, "user:delete"));
        assertEquals(403, ex.getCode());
        verifyNoInteractions(tokenService);
    }

    @Test
    @DisplayName("本地显式关闭内部鉴权（aidemo.internal-auth.enabled=false）→ 保留旧信任行为")
    void shouldTrustWhenExplicitlyDisabled() {
        InternalAuthToken.configure("", true);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-User-Id", "1");
        when(tokenService.hasPermissionCode(1L, "dept:delete")).thenReturn(true);

        assertEquals(1L, checker.require(request, "dept:delete"));
    }

    @Test
    @DisplayName("权限查询失败按无权限处理前的传播路径保持（异常向上抛，fail-closed）")
    void shouldPropagateCheckerFailure() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-User-Id", "1");
        sign(request, "1");
        when(tokenService.hasPermissionCode(1L, "dept:delete"))
                .thenThrow(new IllegalStateException("redis down"));

        assertThrows(IllegalStateException.class, () -> checker.require(request, "dept:delete"));
        verify(tokenService).hasPermissionCode(1L, "dept:delete");
    }
}
