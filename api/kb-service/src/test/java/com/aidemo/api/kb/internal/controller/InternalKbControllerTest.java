package com.aidemo.api.kb.internal.controller;

import com.aidemo.api.kb.internal.mapper.KbInternalAssetMapper;
import com.aidemo.common.auth.InternalAuthToken;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.Result;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InternalKbControllerTest {

    private static final String TEST_TOKEN = "test-internal-secret";

    private KbInternalAssetMapper assetMapper;
    private InternalKbController controller;

    @BeforeEach
    void setUp() {
        InternalAuthToken.configure(TEST_TOKEN, true);
        assetMapper = mock(KbInternalAssetMapper.class);
        controller = new InternalKbController(assetMapper);
    }

    @AfterEach
    void tearDown() {
        InternalAuthToken.configure("", false);
    }

    @Test
    void checkAssetExistsShouldValidateEachTargetTypeWithSignedHeaders() throws Exception {
        when(assetMapper.countActiveBase(1L, 1001L)).thenReturn(1L);
        when(assetMapper.countActiveDocument(1L, 2001L)).thenReturn(0L);
        when(assetMapper.countActiveWiki(1L, 3001L)).thenReturn(1L);

        MockHttpServletRequest req = signedRequest(1L, 378852044603129856L);

        InternalKbController.AssetExistsReq spaceBody = new InternalKbController.AssetExistsReq();
        spaceBody.setTargetType("KB_SPACE");
        spaceBody.setTargetId(1001L);
        Result<Boolean> spaceRes = controller.checkAssetExists(spaceBody, req);
        assertEquals(Boolean.TRUE, spaceRes.getData());

        InternalKbController.AssetExistsReq docBody = new InternalKbController.AssetExistsReq();
        docBody.setTargetType("KB_DOCUMENT");
        docBody.setTargetId(2001L);
        Result<Boolean> docRes = controller.checkAssetExists(docBody, req);
        assertEquals(Boolean.FALSE, docRes.getData());

        InternalKbController.AssetExistsReq wikiBody = new InternalKbController.AssetExistsReq();
        wikiBody.setTargetType("KB_WIKI");
        wikiBody.setTargetId(3001L);
        Result<Boolean> wikiRes = controller.checkAssetExists(wikiBody, req);
        assertEquals(Boolean.TRUE, wikiRes.getData());

        InternalKbController.AssetExistsReq unknownBody = new InternalKbController.AssetExistsReq();
        unknownBody.setTargetType("OTHER");
        unknownBody.setTargetId(1L);
        assertEquals(Boolean.FALSE, controller.checkAssetExists(unknownBody, req).getData());
    }

    @Test
    void checkAssetExistsShouldRejectInvalidTokenOrUnsignedCaller() {
        MockHttpServletRequest badTokenReq = new MockHttpServletRequest();
        badTokenReq.addHeader("X-Internal-Token", "wrong");

        InternalKbController.AssetExistsReq body = new InternalKbController.AssetExistsReq();
        body.setTargetType("KB_SPACE");
        body.setTargetId(1001L);

        BusinessException ex1 = assertThrows(BusinessException.class, () -> controller.checkAssetExists(body, badTokenReq));
        assertEquals(401, ex1.getCode());

        MockHttpServletRequest missingUserReq = new MockHttpServletRequest();
        missingUserReq.addHeader("X-Internal-Token", TEST_TOKEN);
        BusinessException ex2 = assertThrows(BusinessException.class, () -> controller.checkAssetExists(body, missingUserReq));
        assertEquals(401, ex2.getCode());
    }

    private static MockHttpServletRequest signedRequest(long tenantId, long userId) throws Exception {
        String ts = String.valueOf(System.currentTimeMillis() / 1000L);
        String userStr = String.valueOf(userId);
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(TEST_TOKEN.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String sig = HexFormat.of().formatHex(mac.doFinal((userStr + ":" + ts).getBytes(StandardCharsets.UTF_8)));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("X-Internal-Token", TEST_TOKEN);
        req.addHeader("X-Tenant-Id", String.valueOf(tenantId));
        req.addHeader("X-User-Id", userStr);
        req.addHeader("X-Operator-Id", userStr);
        req.addHeader("X-User-Ts", ts);
        req.addHeader("X-User-Sig", sig);
        return req;
    }
}
