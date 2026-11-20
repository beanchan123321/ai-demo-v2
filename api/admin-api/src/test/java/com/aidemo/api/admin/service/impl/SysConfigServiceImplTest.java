//@AI-GEN:2026-11-17 [NEW] by [GLM] ZR（系统配置 Logo 校验：data URI/URL 白名单、100KB 上限、普通文本 500 字符边界）
package com.aidemo.api.admin.service.impl;

import com.aidemo.api.admin.mapper.SysConfigMapper;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * 系统配置保存校验：Logo 与普通文本采用不同的长度/格式口径。
 */
@ExtendWith(MockitoExtension.class)
class SysConfigServiceImplTest {

    @Mock
    private SysConfigMapper sysConfigMapper;

    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S1450：@BeforeEach 装配的被测对象按测试生命周期判为局部变量模式，JUnit 标准写法保留字段（跨 @Test 复用），误报豁免
    @SuppressWarnings("java:S1450") // JUnit @BeforeEach 装配 + 跨 @Test 复用为标准测试写法，Sonar 按每测生命周期判误报
    private SysConfigServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new SysConfigServiceImpl(sysConfigMapper);
    }

    @Test
    @DisplayName("Logo 图片 data URI：通过并原样落库")
    void logoDataUriAccepted() {
        String logo = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==";

        assertDoesNotThrow(() -> service.saveAll(Map.of("system.logo", logo), 1L));

        verify(sysConfigMapper).upsert("system.logo", logo, 1, 1L);
    }

    @Test
    @DisplayName("Logo 留空：允许保存，前端回退内置默认图")
    void logoEmptyAccepted() {
        assertDoesNotThrow(() -> service.saveAll(Map.of("system.logo", ""), 1L));

        verify(sysConfigMapper).upsert("system.logo", "", 1, 1L);
    }

    @Test
    @DisplayName("Logo http(s) 地址：允许保存")
    void logoUrlAccepted() {
        String url = "https://cdn.example.com/branding/logo.png";

        assertDoesNotThrow(() -> service.saveAll(Map.of("system.logo", url), 1L));

        verify(sysConfigMapper).upsert("system.logo", url, 1, 1L);
    }

    @Test
    @DisplayName("Logo 超过 200KB 字符：拒绝并提示图片过大")
    void logoTooLargeRejected() {
        String oversized = "data:image/png;base64," + "A".repeat(200_000);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.saveAll(Map.of("system.logo", oversized), 1L));

        assertEquals(400, ex.getCode());
        verifyNoInteractions(sysConfigMapper);
    }

    @Test
    @DisplayName("Logo 非图片 data URI：拒绝（防 html/svg 等可执行内容入配置）")
    void logoNonImageRejected() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.saveAll(Map.of("system.logo", "data:text/html;base64,PHNjcmlwdD4="), 1L));

        assertEquals(400, ex.getCode());
        verifyNoInteractions(sysConfigMapper);
    }

    @Test
    @DisplayName("普通文本配置仍限制 500 字符")
    void textOverLimitRejected() {
        assertThrows(BusinessException.class,
                () -> service.saveAll(Map.of("system.name", "x".repeat(501)), 1L));

        verifyNoInteractions(sysConfigMapper);
    }

    @Test
    @DisplayName("白名单外的配置键：拒绝")
    void unknownKeyRejected() {
        assertThrows(BusinessException.class,
                () -> service.saveAll(Map.of("system.hacked", "x"), 1L));

        verifyNoInteractions(sysConfigMapper);
    }
}