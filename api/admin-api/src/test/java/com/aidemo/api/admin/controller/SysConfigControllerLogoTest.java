// Logo 上传端点装配：按钮权限码 sys-config:edit + 返回 {url}
package com.aidemo.api.admin.controller;

import com.aidemo.api.admin.service.SysConfigService;
import com.aidemo.api.admin.support.ButtonPermissionChecker;
import com.aidemo.common.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 上传端点：权限二次校验使用 sys-config:edit（与保存配置同码），响应体 data 为 {url}。
 */
@ExtendWith(MockitoExtension.class)
class SysConfigControllerLogoTest {

    @Mock
    private SysConfigService sysConfigService;
    @Mock
    private ButtonPermissionChecker buttonPermissionChecker;
    @Mock
    private ObjectProvider<BuildProperties> buildProperties;

    @SuppressWarnings("java:S1450")
    private SysConfigController controller;

    @BeforeEach
    void setUp() {
        controller = new SysConfigController(sysConfigService, buttonPermissionChecker, buildProperties);
    }

    @Test
    @DisplayName("上传 Logo：校验 sys-config:edit 并返回 data URL")
    void uploadLogoReturnsUrl() {
        MockMultipartFile file = new MockMultipartFile("file", "logo.png", "image/png", new byte[] {1, 2, 3});
        MultipartHttpServletRequest request = mock(MultipartHttpServletRequest.class);
        when(request.getFile("file")).thenReturn(file);
        when(buttonPermissionChecker.require(request, "sys-config:edit")).thenReturn(7L);
        when(sysConfigService.uploadLogo(file, 7L)).thenReturn("data:image/png;base64,AAAA");

        Result<Map<String, String>> result = controller.uploadLogo(request);

        assertEquals(200, result.getCode());
        assertEquals("data:image/png;base64,AAAA", result.getData().get("url"));
        verify(sysConfigService).uploadLogo(file, 7L);
    }
}
