//@AI-GEN:2026-11-15 [NEW] by [GLM] CHB - 2026-11-15 FIX 回归单测：①bind 已启用用户禁止重绑降级（COD-AUTH-02）②verifyPlain 节流锁定（5 次/30 分钟窗口锁 15 分钟）③同窗重放拦截（SADD 原子判重）④成功清零失败计数
package com.aidemo.api.admin.service;

import com.aidemo.api.admin.entity.SysUser;
import com.aidemo.api.admin.mapper.SysUserMapper;
import com.aidemo.api.admin.util.TotpUtil;
import com.aidemo.common.config.SecurityProperties;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.Sm4Util;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * TotpService 单元测试（2026-11-15 FIX 三类防护）。
 * <p>Redis 失败计数走 Lua（INCR+首次 EXPIRE 原子），测试按生产 key 结构精确桩定
 * （totp:attempts:{userId} / totp:lock:{userId} / totp:used-step:{userId}）。</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TotpServiceTest {

    private static final Long USER_ID = 42L;
    /** 32 个 hex 字符 = 16 字节 SM4 密钥（与生产 SecurityProperties.sm4Key 同格式） */
    private static final String SM4_KEY = "00112233445566778899aabbccddeeff";
    private static final String ATTEMPTS_KEY = "totp:attempts:" + USER_ID;
    private static final String LOCK_KEY = "totp:lock:" + USER_ID;
    private static final String USED_STEP_KEY = "totp:used-step:" + USER_ID;

    @Mock private StringRedisTemplate redisTemplate;
    @Mock private SysUserMapper sysUserMapper;
    @Mock private SecurityProperties securityProperties;
    @Mock private ValueOperations<String, String> valueOperations;
    @Mock private SetOperations<String, String> setOperations;

    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S1450：@BeforeEach 装配的被测对象按测试生命周期判为局部变量模式，JUnit 标准写法保留字段（跨 @Test 复用），误报豁免
    @SuppressWarnings("java:S1450") // JUnit @BeforeEach 装配 + 跨 @Test 复用为标准测试写法，Sonar 按每测生命周期判误报
    private TotpService totpService;

    @BeforeEach
    void setUp() {
        totpService = new TotpService(redisTemplate, sysUserMapper, securityProperties);
        lenient().when(securityProperties.getSm4()).thenReturn(SM4_KEY);
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        lenient().when(redisTemplate.opsForSet()).thenReturn(setOperations);
    }

    /** 构造已绑定用户：随机密钥以 SM4 加密落库（生产同构） */
    private SysUser boundUser(int totpEnabled) {
        SysUser user = new SysUser();
        user.setId(USER_ID);
        user.setTotpSecret(Sm4Util.encryptToIvPrefixedHex(TotpUtil.generateSecret(), SM4_KEY));
        user.setTotpEnabled(totpEnabled);
        return user;
    }

    /** 解出用户密钥明文（测试内复用，保证 code 与 step 同源） */
    private String plainSecretOf(SysUser user) {
        return Sm4Util.decryptWithIvPrefix(user.getTotpSecret(), SM4_KEY);
    }

    /** 构造指定时间步的有效 6 位码（verify 命中时 matchedTimeStep 恒返回同一 step，跨步长边界亦成立） */
    private String codeAtStep(SysUser user, long step) {
        return TotpUtil.codeForStep(plainSecretOf(user), step);
    }

    /** 构造必然无效的 6 位码（排除 ±1 窗口的全部合法码，确定性不撞真码） */
    private String invalidCodeFor(SysUser user) {
        String plain = plainSecretOf(user);
        long step = TotpUtil.currentStep();
        for (int i = 0; i < 1_000_000; i++) {
            String candidate = String.format("%06d", i);
            boolean hitsWindow = candidate.equals(TotpUtil.codeForStep(plain, step - 1))
                    || candidate.equals(TotpUtil.codeForStep(plain, step))
                    || candidate.equals(TotpUtil.codeForStep(plain, step + 1));
            if (!hitsWindow) {
                return candidate;
            }
        }
        throw new IllegalStateException("unreachable");
    }

    // ========== 2026-11-15 FIX ①：bind 重绑降级 ==========

    @Test
    @DisplayName("bind：用户已启用 TOTP → 抛'已绑定，请先停用后再重新绑定'且不覆写密钥")
    void bindShouldRejectWhenAlreadyEnabled() {
        SysUser enabled = boundUser(1);
        when(sysUserMapper.selectById(USER_ID)).thenReturn(enabled);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> totpService.bind(USER_ID, "admin"));
        assertTrue(ex.getMessage().contains("已绑定，请先停用后再重新绑定"));
        verify(sysUserMapper, never()).updateTotpSecret(any(SysUser.class));
    }

    @Test
    @DisplayName("bind：未启用（含未绑定/不存在）→ 正常生成新密钥（未启用态落库）")
    void bindShouldProceedWhenNotEnabled() {
        when(sysUserMapper.selectById(USER_ID)).thenReturn(boundUser(0));

        var result = assertDoesNotThrow(() -> totpService.bind(USER_ID, "admin"));
        assertTrue(result.containsKey("secret") && result.containsKey("otpauthUrl"));
        verify(sysUserMapper).updateTotpSecret(any(SysUser.class));
    }

    // ========== 2026-11-15 FIX ②：节流锁定 ==========

    @Test
    @DisplayName("锁定 key 存在（窗口内失败 5 次）→ 明确报'尝试次数过多'且不执行业务")
    void verifyShouldRejectWhenLocked() {
        SysUser user = boundUser(1);
        when(sysUserMapper.selectById(USER_ID)).thenReturn(user);
        when(redisTemplate.hasKey(LOCK_KEY)).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> totpService.enable(USER_ID, codeAtStep(user, TotpUtil.currentStep())));
        assertTrue(ex.getMessage().contains("尝试次数过多"));
        verify(sysUserMapper, never()).enableTotp(USER_ID);
    }

    @Test
    @DisplayName("验证失败 → INCR 失败计数；计数未达上限不置锁")
    void verifyShouldCountFailureWithoutLockBelowThreshold() {
        SysUser user = boundUser(1);
        when(sysUserMapper.selectById(USER_ID)).thenReturn(user);
        when(redisTemplate.hasKey(LOCK_KEY)).thenReturn(false);
        when(redisTemplate.execute(any(DefaultRedisScript.class), eq(List.of(ATTEMPTS_KEY)), any()))
                .thenReturn(3L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> totpService.enable(USER_ID, invalidCodeFor(user)));
        assertTrue(ex.getMessage().contains("动态码错误"));
        verify(valueOperations, never()).set(eq(LOCK_KEY), anyString(), any(Duration.class));
        verify(sysUserMapper, never()).enableTotp(USER_ID);
    }

    @Test
    @DisplayName("失败计数达 5 → 置 15 分钟锁定 key（totp:lock:{userId}，TTL=900s）")
    void verifyShouldLockWhenAttemptsReachMax() {
        SysUser user = boundUser(1);
        when(sysUserMapper.selectById(USER_ID)).thenReturn(user);
        when(redisTemplate.hasKey(LOCK_KEY)).thenReturn(false);
        when(redisTemplate.execute(any(DefaultRedisScript.class), eq(List.of(ATTEMPTS_KEY)), any()))
                .thenReturn(5L);

        assertThrows(BusinessException.class, () -> totpService.enable(USER_ID, invalidCodeFor(user)));
        verify(valueOperations).set(eq(LOCK_KEY), eq("5"), eq(Duration.ofSeconds(900)));
    }

    @Test
    @DisplayName("验证成功 → 清零失败计数（删除 totp:attempts key）")
    void verifyShouldClearAttemptsOnSuccess() {
        SysUser user = boundUser(1);
        when(sysUserMapper.selectById(USER_ID)).thenReturn(user);
        when(redisTemplate.hasKey(LOCK_KEY)).thenReturn(false);
        long step = TotpUtil.currentStep();
        when(setOperations.add(eq(USED_STEP_KEY), eq(String.valueOf(step)))).thenReturn(1L);

        assertDoesNotThrow(() -> totpService.enable(USER_ID, codeAtStep(user, step)));
        verify(redisTemplate).delete(ATTEMPTS_KEY);
        verify(sysUserMapper).enableTotp(USER_ID);
    }

    // ========== 2026-11-15 FIX ③：同窗重放拦截 ==========

    @Test
    @DisplayName("同一 6 位码窗口内重放 → SADD 返回 0，报'动态码已被使用'并计一次失败")
    void verifyShouldRejectReplayWithinWindow() {
        SysUser user = boundUser(1);
        when(sysUserMapper.selectById(USER_ID)).thenReturn(user);
        when(redisTemplate.hasKey(LOCK_KEY)).thenReturn(false);
        long step = TotpUtil.currentStep();
        when(setOperations.add(eq(USED_STEP_KEY), eq(String.valueOf(step)))).thenReturn(0L);
        when(redisTemplate.execute(any(DefaultRedisScript.class), eq(List.of(ATTEMPTS_KEY)), any()))
                .thenReturn(1L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> totpService.enable(USER_ID, codeAtStep(user, step)));
        assertTrue(ex.getMessage().contains("动态码已被使用"));
        verify(sysUserMapper, never()).enableTotp(USER_ID);
    }

    @Test
    @DisplayName("首次有效验证 → SADD 新时间步 + 90s TTL（重放窗口约覆盖 ±1 步长）")
    void verifyShouldRecordUsedStepWithTtl() {
        SysUser user = boundUser(1);
        when(sysUserMapper.selectById(USER_ID)).thenReturn(user);
        when(redisTemplate.hasKey(LOCK_KEY)).thenReturn(false);
        long step = TotpUtil.currentStep();
        when(setOperations.add(eq(USED_STEP_KEY), eq(String.valueOf(step)))).thenReturn(1L);
        when(redisTemplate.expire(eq(USED_STEP_KEY), any(Duration.class))).thenReturn(true);

        assertDoesNotThrow(() -> totpService.enable(USER_ID, codeAtStep(user, step)));
        verify(redisTemplate).expire(USED_STEP_KEY, Duration.ofSeconds(90));
    }

    // ========== verifyCode（登录第二步共用口径） ==========

    @Test
    @DisplayName("verifyCode：登录第二步同样受节流与重放拦截（锁定时报'尝试次数过多'）")
    void verifyCodeShouldShareThrottle() {
        SysUser user = boundUser(1);
        when(redisTemplate.hasKey(LOCK_KEY)).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> totpService.verifyCode(user, codeAtStep(user, TotpUtil.currentStep())));
        assertTrue(ex.getMessage().contains("尝试次数过多"));
    }

    @Test
    @DisplayName("disable：未绑定验证器 → '请先绑定验证器'")
    void disableShouldRejectWhenNotBound() {
        when(sysUserMapper.selectById(USER_ID)).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> totpService.disable(USER_ID, "123456"));
        assertTrue(ex.getMessage().contains("请先绑定验证器"));
    }
}
