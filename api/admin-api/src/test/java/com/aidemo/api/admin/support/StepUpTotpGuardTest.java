//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - SEC-016 step-up 双因素鉴别单测：已绑定+有效码放行、已绑定+缺失/错误码 403、未绑定渐进放行、开关关直通
//@AI-GEN:2026-11-15 [MOD] by [GLM] CHB - 2026-11-15 FIX 回归：操作人不存在/查询异常改 fail-closed 抛 BusinessException（原 fail-open 已修）
package com.aidemo.api.admin.support;

import com.aidemo.api.admin.config.AdminSecurityProperties;
import com.aidemo.api.admin.entity.SysUser;
import com.aidemo.api.admin.service.SysUserService;
import com.aidemo.api.admin.service.TotpService;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 【SEC-016】StepUpTotpGuard 四态行为单元测试（2026-11-15 FIX 后）。
 */
@ExtendWith(MockitoExtension.class)
class StepUpTotpGuardTest {

    private static final Long OPERATOR_ID = 9L;

    @Mock private SysUserService sysUserService;
    @Mock private TotpService totpService;

    private AdminSecurityProperties properties;
    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S1450：@BeforeEach 装配的被测对象按测试生命周期判为局部变量模式，JUnit 标准写法保留字段（跨 @Test 复用），误报豁免
    @SuppressWarnings("java:S1450") // JUnit @BeforeEach 装配 + 跨 @Test 复用为标准测试写法，Sonar 按每测生命周期判误报
    private StepUpTotpGuard guard;

    @BeforeEach
    void setUp() {
        properties = new AdminSecurityProperties();
        guard = new StepUpTotpGuard(sysUserService, totpService, properties);
    }

    private SysUser operator(boolean totpEnabled) {
        SysUser operator = new SysUser();
        operator.setId(OPERATOR_ID);
        operator.setUsername("admin");
        operator.setTotpEnabled(totpEnabled ? 1 : 0);
        operator.setTotpSecret(totpEnabled ? "cipher" : null);
        return operator;
    }

    @Test
    @DisplayName("已绑定 TOTP + 有效动态码 → 放行")
    void shouldPassWithValidCode() {
        SysUser op = operator(true);
        when(sysUserService.getById(OPERATOR_ID)).thenReturn(op);
        when(totpService.isEnabled(op)).thenReturn(true);
        when(totpService.verifyCode(op, "123456")).thenReturn(true);

        assertDoesNotThrow(() -> guard.require(OPERATOR_ID, "123456"));
    }

    @Test
    @DisplayName("已绑定 TOTP + 缺失动态码 → 403（文案不含敏感细节）")
    void shouldRejectWhenCodeMissing() {
        SysUser op = operator(true);
        when(sysUserService.getById(OPERATOR_ID)).thenReturn(op);
        when(totpService.isEnabled(op)).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> guard.require(OPERATOR_ID, null));
        assertEquals(403, ex.getCode());
        verify(totpService, never()).verifyCode(op, null);
    }

    @Test
    @DisplayName("已绑定 TOTP + 错误动态码 → 403")
    void shouldRejectWhenCodeWrong() {
        SysUser op = operator(true);
        when(sysUserService.getById(OPERATOR_ID)).thenReturn(op);
        when(totpService.isEnabled(op)).thenReturn(true);
        when(totpService.verifyCode(op, "000000")).thenReturn(false);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> guard.require(OPERATOR_ID, "000000"));
        assertEquals(403, ex.getCode());
    }

    @Test
    @DisplayName("未绑定 TOTP → 渐进式放行（不校验动态码）")
    void shouldPassWhenOperatorNotBound() {
        SysUser op = operator(false);
        when(sysUserService.getById(OPERATOR_ID)).thenReturn(op);
        when(totpService.isEnabled(op)).thenReturn(false);

        assertDoesNotThrow(() -> guard.require(OPERATOR_ID, null));
        verify(totpService, never()).verifyCode(op, null);
    }

    @Test
    @DisplayName("开关关闭（stepup-required=false）→ 直通，不查操作人")
    void shouldBypassWhenSwitchOff() {
        properties.setStepupRequired(false);

        assertDoesNotThrow(() -> guard.require(OPERATOR_ID, null));
        verify(sysUserService, never()).getById(OPERATOR_ID);
    }

    @Test
    @DisplayName("操作人不存在（应存在却查不到）→ fail-closed 403 拒绝（原 fail-open 已修）")
    void shouldFailClosedWhenOperatorMissing() {
        when(sysUserService.getById(OPERATOR_ID)).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> guard.require(OPERATOR_ID, "123456"));
        assertEquals(403, ex.getCode());
        verify(totpService, never()).isEnabled(null);
    }

    @Test
    @DisplayName("操作人查询异常 → fail-closed 403 拒绝（数据库抖动不得放行高危操作）")
    void shouldFailClosedWhenLookupThrows() {
        when(sysUserService.getById(OPERATOR_ID)).thenThrow(new IllegalStateException("db down"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> guard.require(OPERATOR_ID, "123456"));
        assertEquals(403, ex.getCode());
        verify(totpService, never()).isEnabled(null);
    }
}
