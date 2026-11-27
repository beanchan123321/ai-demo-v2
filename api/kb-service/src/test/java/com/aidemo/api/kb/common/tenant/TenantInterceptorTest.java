package com.aidemo.api.kb.common.tenant;

import com.aidemo.common.auth.InternalAuthToken;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TenantInterceptorTest {

    private final TenantInterceptor interceptor = new TenantInterceptor(5L);
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @BeforeAll
    static void disableInternalAuthSignature() {
        // 显式关闭时身份头视为可信，便于单测；签名校验逻辑属 common，已有自己的测试
        InternalAuthToken.configure("", true);
    }

    @AfterAll
    static void restore() {
        InternalAuthToken.configure("", false);
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    @Test
    void missingIdentityIsUnauthorized() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> interceptor.preHandle(new MockHttpServletRequest(), response, null));
        assertEquals(401, ex.getCode());
        assertNull(TenantContext.get());
    }

    @Test
    void defaultsTenantWhenHeaderAbsent() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("X-User-Id", "7");

        assertTrue(interceptor.preHandle(req, response, null));

        assertEquals(5L, TenantContext.tenantId());
        assertEquals(7L, TenantContext.userId());
        assertTrue(TenantContext.aclRoles().isEmpty());
    }

    @Test
    void parsesTenantAndRolesFromHeaders() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("X-User-Id", "7");
        req.addHeader("X-Tenant-Id", "3");
        req.addHeader("X-Acl-Roles", "admin, editor ,,");

        interceptor.preHandle(req, response, null);

        assertEquals(3L, TenantContext.tenantId());
        assertEquals(Set.of("admin", "editor"), TenantContext.aclRoles());
    }

    @Test
    void invalidTenantHeaderIsBadRequest() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("X-User-Id", "7");
        req.addHeader("X-Tenant-Id", "abc");
        assertEquals(400, assertThrows(BusinessException.class, () -> interceptor.preHandle(req, response, null)).getCode());

        MockHttpServletRequest neg = new MockHttpServletRequest();
        neg.addHeader("X-User-Id", "7");
        neg.addHeader("X-Tenant-Id", "-1");
        assertEquals(400, assertThrows(BusinessException.class, () -> interceptor.preHandle(neg, response, null)).getCode());
    }

    @Test
    void afterCompletionClearsContext() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("X-User-Id", "7");
        interceptor.preHandle(req, response, null);

        interceptor.afterCompletion(req, response, null, null);

        assertNull(TenantContext.get());
        assertEquals(401, assertThrows(BusinessException.class, TenantContext::tenantId).getCode());
    }
}
