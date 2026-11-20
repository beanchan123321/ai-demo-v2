//@AI-GEN:2026-11-15 [NEW] by [GLM] CHB（外观偏好数据表实现回归测试）
package com.aidemo.api.admin.service;

import com.aidemo.api.admin.entity.SysUserSkinPreference;
import com.aidemo.api.admin.mapper.SysUserSkinPreferenceMapper;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SysUserSkinPreferenceServiceTest {

    private final SysUserSkinPreferenceMapper mapper = mock(SysUserSkinPreferenceMapper.class);
    private final SysUserSkinPreferenceService service = new SysUserSkinPreferenceService(mapper);

    @Test
    @DisplayName("无偏好记录返回 null（前端回落默认皮肤）")
    void getSkinIdReturnsNullWhenAbsent() {
        when(mapper.selectByUserId(1L)).thenReturn(null);
        assertNull(service.getSkinId(1L));
    }

    @Test
    @DisplayName("有记录返回已存皮肤")
    void getSkinIdReturnsStoredValue() {
        SysUserSkinPreference pref = new SysUserSkinPreference();
        pref.setUserId(1L);
        pref.setSkinId("dark");
        when(mapper.selectByUserId(1L)).thenReturn(pref);
        assertEquals("dark", service.getSkinId(1L));
    }

    @Test
    @DisplayName("保存走 upsert 且传递本人 userId")
    void saveUpsertsForSelf() {
        when(mapper.upsert(eq(7L), eq("ocean-blue"))).thenReturn(1);
        service.save(7L, "ocean-blue");
        verify(mapper).upsert(7L, "ocean-blue");
    }

    @Test
    @DisplayName("upsert 0 行视为保存失败（不静默成功）")
    void saveFailsWhenNoRowsAffected() {
        when(mapper.upsert(any(), any())).thenReturn(0);
        assertThrows(BusinessException.class, () -> service.save(7L, "dark"));
    }
}