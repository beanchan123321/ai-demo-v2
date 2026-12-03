package com.aidemo.api.admin.controller;

import com.aidemo.api.admin.service.SysDepartmentService;
import com.aidemo.common.auth.InternalAuthToken;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.Result;
import com.aidemo.common.util.ServletRequestUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InternalOrgControllerTest {

    private static final String TOKEN = "unit-test-internal-token-32bytes!";

    @Mock
    private SysDepartmentService departmentService;

    @AfterEach
    void tearDown() {
        InternalAuthToken.configure("", false);
    }

    @Test
    void userScopeRejectsMissingInternalToken() {
        InternalAuthToken.configure(TOKEN, false);
        InternalOrgController controller = new InternalOrgController(departmentService);
        MockHttpServletRequest req = new MockHttpServletRequest();
        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.userScope(req, Map.of("userId", 10L)));
        assertEquals(403, ex.getCode());
    }

    @Test
    void userScopeReturnsVisibleDeptIdsWhenSigned() throws Exception {
        InternalAuthToken.configure(TOKEN, false);
        InternalOrgController controller = new InternalOrgController(departmentService);
        when(departmentService.getVisibleDepartmentIds(200L)).thenReturn(List.of(10L, 11L, 12L));

        String ts = String.valueOf(System.currentTimeMillis() / 1000L);
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("X-Internal-Token", TOKEN);
        req.addHeader("X-User-Id", "200");
        req.addHeader("X-User-Ts", ts);
        req.addHeader("X-User-Sig", hmac("200:" + ts));
        req.addHeader("X-Tenant-Id", "1");
        req.addHeader("X-Tenant-Sig", ServletRequestUtil.signTenant(TOKEN, "200", "1", ts));

        Result<Map<String, Object>> result = controller.userScope(req, Map.of("userId", 200L));
        assertEquals(200, result.getCode());
        assertEquals(List.of(10L, 11L, 12L), result.getData().get("deptIds"));
    }

    private static String hmac(String payload) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(TOKEN.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
    }
}
