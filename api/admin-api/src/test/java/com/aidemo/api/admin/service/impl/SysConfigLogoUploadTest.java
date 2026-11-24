// 系统 Logo 上传：文件头真类型校验、100KB 上限、data URL 落库与公开读取不脱敏
package com.aidemo.api.admin.service.impl;

import com.aidemo.api.admin.entity.SysConfig;
import com.aidemo.api.admin.mapper.SysConfigMapper;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Logo 上传行为：真实类型只认文件头（Content-Type/扩展名可伪造），超限与空文件在写库前拒绝。
 */
@ExtendWith(MockitoExtension.class)
class SysConfigLogoUploadTest {

    /** 1x1 PNG（合法文件头 + IEND） */
    private static final String PNG_BASE64 =
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==";
    private static final byte[] PNG_BYTES = Base64.getDecoder().decode(PNG_BASE64);

    @Mock
    private SysConfigMapper sysConfigMapper;

    @SuppressWarnings("java:S1450") // JUnit @BeforeEach 装配 + 跨 @Test 复用为标准测试写法
    private SysConfigServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new SysConfigServiceImpl(sysConfigMapper);
    }

    @Test
    @DisplayName("合法 PNG：转 data URL 并以公开标志写入 system.logo")
    void pngAccepted() {
        MockMultipartFile file = new MockMultipartFile("file", "logo.png", "image/png", PNG_BYTES);

        String url = service.uploadLogo(file, 7L);

        assertEquals("data:image/png;base64," + PNG_BASE64, url);
        verify(sysConfigMapper).upsert("system.logo", url, 1, 7L);
    }

    @Test
    @DisplayName("超过 100KB：拒绝且不写库")
    void oversizeRejected() {
        byte[] oversized = new byte[102_401];
        System.arraycopy(PNG_BYTES, 0, oversized, 0, PNG_BYTES.length);
        MockMultipartFile file = new MockMultipartFile("file", "logo.png", "image/png", oversized);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.uploadLogo(file, 7L));

        assertEquals(400, ex.getCode());
        assertTrue(ex.getMessage().contains("100KB"), ex.getMessage());
        verifyNoInteractions(sysConfigMapper);
    }

    @Test
    @DisplayName("伪装扩展名（.png 实为文本）：按文件头拒绝")
    void disguisedPngRejected() {
        MockMultipartFile file = new MockMultipartFile("file", "logo.png", "image/png",
                "this is not an image".getBytes(StandardCharsets.UTF_8));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.uploadLogo(file, 7L));

        assertEquals(400, ex.getCode());
        assertTrue(ex.getMessage().contains("PNG/JPEG/WebP"), ex.getMessage());
        verifyNoInteractions(sysConfigMapper);
    }

    @Test
    @DisplayName("JPEG/WebP：按文件头识别并生成对应 MIME 的 data URL")
    void jpegAndWebpAccepted() {
        byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10, 'J', 'F', 'I', 'F', 0x00, 0x01};
        byte[] webp = {'R', 'I', 'F', 'F', 0x24, 0x00, 0x00, 0x00, 'W', 'E', 'B', 'P', 'V', 'P', '8', ' '};

        assertEquals("data:image/jpeg;base64," + Base64.getEncoder().encodeToString(jpeg),
                service.uploadLogo(new MockMultipartFile("file", "logo.jpg", "image/jpeg", jpeg), 7L));
        assertEquals("data:image/webp;base64," + Base64.getEncoder().encodeToString(webp),
                service.uploadLogo(new MockMultipartFile("file", "logo.webp", "image/webp", webp), 7L));
    }

    @Test
    @DisplayName("GIF 等其它格式：即使 Content-Type 声明为图片也拒绝")
    void gifRejected() {
        byte[] gif = {'G', 'I', 'F', '8', '9', 'a', 0x01, 0x00, 0x01, 0x00};
        MockMultipartFile file = new MockMultipartFile("file", "logo.gif", "image/gif", gif);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.uploadLogo(file, 7L));

        assertEquals(400, ex.getCode());
        verifyNoInteractions(sysConfigMapper);
    }

    @Test
    @DisplayName("空文件：拒绝且不写库")
    void emptyRejected() {
        MockMultipartFile file = new MockMultipartFile("file", "logo.png", "image/png", new byte[0]);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.uploadLogo(file, 7L));

        assertEquals(400, ex.getCode());
        verifyNoInteractions(sysConfigMapper);
    }

    @Test
    @DisplayName("公开配置原样返回 system.logo data URL（不被脱敏或截断）")
    void publicMapKeepsLogo() {
        String logo = "data:image/png;base64," + PNG_BASE64;
        SysConfig config = new SysConfig();
        config.setConfigKey("system.logo");
        config.setConfigValue(logo);
        when(sysConfigMapper.selectPublic()).thenReturn(List.of(config));

        assertEquals(logo, service.getPublicMap().get("system.logo"));
    }
}
