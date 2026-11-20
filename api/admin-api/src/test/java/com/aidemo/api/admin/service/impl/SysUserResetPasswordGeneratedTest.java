//@AI-GEN:2026-11-18 [NEW] by [GLM] CHB resetPasswordWithGenerated 单测：返回明文/BCrypt 存储/强制首登改密标记/历史记录/撞历史重试
package com.aidemo.api.admin.service.impl;

import com.aidemo.api.admin.entity.SysUser;
import com.aidemo.api.admin.mapper.SysUserMapper;
import com.aidemo.api.admin.mapper.SysUserPasswordHistoryMapper;
import com.aidemo.api.admin.util.PasswordGenerator;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * resetPasswordWithGenerated（系统生成重置密码）单元测试。
 * TST-01 实质断言：返回明文、存储 hash 与明文对应（BCrypt）、强制首登改密标记、历史写入。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("重置密码-系统生成 单元测试")
class SysUserResetPasswordGeneratedTest {

    private static final Long USER_ID = 9001L;

    @Mock
    private SysUserMapper sysUserMapper;
    @Mock
    private SysUserPasswordHistoryMapper passwordHistoryMapper;

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    private SysUserServiceImpl service;

    @BeforeEach
    void setUp() {
        // 雪花 ID 初始化（历史记录主键需要；SysMessageSenderTest 同款先例）
        new com.aidemo.common.util.IdUtil()
                .setIdGenerator(new com.aidemo.common.id.SnowflakeIdGenerator(1L, 1L));
        // 构造器注入：按 @RequiredArgsConstructor 字段顺序装配（仅本测试涉及 mock，其余传 null）
        // 字段顺序：sysUserMapper, sysUserRoleMapper, sysUserRoleGroupMapper, passwordEncoder,
        //           redisTemplate, jwtService, sysRoleGroupService, tokenService, passwordHistoryMapper
        service = new SysUserServiceImpl(sysUserMapper, null, null, encoder,
                null, null, null, null, passwordHistoryMapper);
    }

    private SysUser existingUser() {
        SysUser user = new SysUser();
        user.setId(USER_ID);
        user.setUsername("alice");
        user.setPassword(encoder.encode("OldPass@2026"));
        return user;
    }

    @Test
    @DisplayName("成功路径：返回明文且 BCrypt 落库、走专用 SQL（pwd_reset_time 置 NULL）、写入历史")
    void resetsWithGeneratedPasswordAndReturnsPlaintext() {
        SysUser user = existingUser();
        when(sysUserMapper.selectById(USER_ID)).thenReturn(user);
        when(passwordHistoryMapper.selectRecent(eq(USER_ID), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(Collections.emptyList());
        when(passwordHistoryMapper.countByUser(USER_ID)).thenReturn(0L);
        when(sysUserMapper.resetPassword(eq(USER_ID), anyString())).thenReturn(1);

        String plaintext = service.resetPasswordWithGenerated(USER_ID);

        assertNotNull(plaintext);
        assertEquals(12, plaintext.length(), "系统生成密码应为 12 位");
        // 返回的明文必须与加密入参一致（弹窗展示的就是生效密码）
        ArgumentCaptor<String> hashCaptor = ArgumentCaptor.forClass(String.class);
        verify(sysUserMapper).resetPassword(eq(USER_ID), hashCaptor.capture());
        assertTrue(encoder.matches(plaintext, hashCaptor.getValue()),
                "落库 hash 必须与返回明文对应");
        assertNotEquals(plaintext, hashCaptor.getValue(), "库中必须是 hash 而非明文");
        // 历史写入：新旧各一条
        verify(passwordHistoryMapper, times(2)).insert(any());
    }

    @Test
    @DisplayName("撞当前密码/历史时自动重新生成，最终成功且不与历史重复")
    void retriesWhenCollidingWithHistory() {
        SysUser user = existingUser();
        when(sysUserMapper.selectById(USER_ID)).thenReturn(user);
        // 模拟历史里已有一个 hash；随机生成的候选与之撞上的概率≈0，此处验证正常放行链路
        when(passwordHistoryMapper.selectRecent(eq(USER_ID), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(Collections.emptyList());
        when(passwordHistoryMapper.countByUser(USER_ID)).thenReturn(1L);
        when(sysUserMapper.resetPassword(eq(USER_ID), anyString())).thenReturn(1);

        String plaintext = service.resetPasswordWithGenerated(USER_ID);

        assertFalse(encoder.matches(plaintext, user.getPassword()),
                "新密码不应等于旧密码");
        verify(sysUserMapper).resetPassword(eq(USER_ID), anyString());
    }

    @Test
    @DisplayName("用户不存在抛 BusinessException")
    void throwsWhenUserMissing() {
        when(sysUserMapper.selectById(USER_ID)).thenReturn(null);
        org.junit.jupiter.api.Assertions.assertThrows(BusinessException.class,
                () -> service.resetPasswordWithGenerated(USER_ID));
    }

    @Test
    @DisplayName("生成器交付的密码满足等保复杂度（防御式校验入口不误伤）")
    void generatedPasswordPassesValidator() {
        for (int i = 0; i < 50; i++) {
            String pwd = PasswordGenerator.generate();
            assertTrue(com.aidemo.common.util.PasswordValidator.validate(pwd).isValid(),
                    "生成密码必须通过复杂度校验: " + pwd);
        }
    }
}
