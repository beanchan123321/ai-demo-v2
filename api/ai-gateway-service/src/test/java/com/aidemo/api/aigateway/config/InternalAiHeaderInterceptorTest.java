package com.aidemo.api.aigateway.config;

import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.*;

class InternalAiHeaderInterceptorTest {

    private final InternalAiHeaderInterceptor interceptor = new InternalAiHeaderInterceptor();

    @Test
    void validHeadersShouldPass() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Tenant-Id", "1");
        request.addHeader("X-Caller-Service", "kb-service");
        request.addHeader("X-Biz-Scene", "kb-ingestion");

        assertTrue(interceptor.preHandle(request, new MockHttpServletResponse(), new Object()));
    }

    @Test
    void missingOrInvalidHeadersShouldThrow() {
        MockHttpServletRequest noTenant = new MockHttpServletRequest();
        noTenant.addHeader("X-Caller-Service", "kb-service");
        noTenant.addHeader("X-Biz-Scene", "kb-ingestion");
        assertThrows(BusinessException.class,
                () -> interceptor.preHandle(noTenant, new MockHttpServletResponse(), new Object()));

        MockHttpServletRequest badTenant = new MockHttpServletRequest();
        badTenant.addHeader("X-Tenant-Id", "abc");
        badTenant.addHeader("X-Caller-Service", "kb-service");
        badTenant.addHeader("X-Biz-Scene", "kb-ingestion");
        assertThrows(BusinessException.class,
                () -> interceptor.preHandle(badTenant, new MockHttpServletResponse(), new Object()));

        MockHttpServletRequest noCaller = new MockHttpServletRequest();
        noCaller.addHeader("X-Tenant-Id", "1");
        noCaller.addHeader("X-Biz-Scene", "kb-ingestion");
        assertThrows(BusinessException.class,
                () -> interceptor.preHandle(noCaller, new MockHttpServletResponse(), new Object()));

        MockHttpServletRequest noScene = new MockHttpServletRequest();
        noScene.addHeader("X-Tenant-Id", "1");
        noScene.addHeader("X-Caller-Service", "kb-service");
        assertThrows(BusinessException.class,
                () -> interceptor.preHandle(noScene, new MockHttpServletResponse(), new Object()));
    }
}
