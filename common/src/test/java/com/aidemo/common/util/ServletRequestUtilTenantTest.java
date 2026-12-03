package com.aidemo.common.util;

import com.aidemo.common.auth.InternalAuthToken;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ServletRequestUtilTenantTest {

    private static final String TOKEN = "test-internal-token-32-chars-minimum";

    @AfterEach
    void tearDown() {
        InternalAuthToken.configure("", false);
    }

    @Test
    @DisplayName("合法 X-Tenant-Id 与 X-Tenant-Sig 验签通过")
    void acceptsValidTenantSignature() {
        InternalAuthToken.configure(TOKEN, false);
        String ts = String.valueOf(System.currentTimeMillis() / 1000L);
        String tenantSig = ServletRequestUtil.signTenant(TOKEN, "42", "9", ts);

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("X-User-Id", "42");
        req.addHeader("X-User-Ts", ts);
        req.addHeader("X-Tenant-Id", "9");
        req.addHeader("X-Tenant-Sig", tenantSig);

        assertEquals(9L, ServletRequestUtil.getTrustedTenantId(req, 1L));
    }

    @Test
    @DisplayName("篡改 X-Tenant-Id 或伪造签名被 401 拦截")
    void rejectsTamperedTenantId() {
        InternalAuthToken.configure(TOKEN, false);
        String ts = String.valueOf(System.currentTimeMillis() / 1000L);
        String tenantSig = ServletRequestUtil.signTenant(TOKEN, "42", "9", ts);

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("X-User-Id", "42");
        req.addHeader("X-User-Ts", ts);
        req.addHeader("X-Tenant-Id", "999"); // 篡改租户 ID
        req.addHeader("X-Tenant-Sig", tenantSig);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> ServletRequestUtil.getTrustedTenantId(req, 1L));
        assertEquals(401, ex.getCode());
    }
}
