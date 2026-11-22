//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN
package com.aidemo.api.bi.service.impl;

import com.aidemo.api.bi.entity.BiPanelGroup;
import com.aidemo.api.bi.entity.BiPanelLink;
import com.aidemo.api.bi.mapper.BiChartViewMapper;
import com.aidemo.api.bi.mapper.BiPanelGroupMapper;
import com.aidemo.api.bi.mapper.BiPanelLinkMapper;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.aidemo.common.util.TimeZones;

/**
 * 【等保2.0 B4-5】公开分享链接（免登录入口）访问控制回归。
 *
 * <p>这是全系统唯一不需要 token 的业务入口，回归点集中在：失效/过期一律拒绝、
 * 密码连续错误 5 次锁定、历史明文密码校验后升级为 BCrypt、缺分享者上下文拒绝。
 */
@ExtendWith(MockitoExtension.class)
class LinkServiceImplSecurityTest {

    @Mock
    private BiPanelLinkMapper linkMapper;
    @Mock
    private BiPanelGroupMapper panelGroupMapper;
    @Mock
    private BiChartViewMapper chartViewMapper;
    @Mock
    private com.aidemo.api.bi.service.PanelService panelService;
    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;

    private LinkServiceImpl service;

    @BeforeEach
    void setUp() {
        // IdUtil 是 Spring 注入的静态持有者，单测里需要手动装配雪花生成器
        new com.aidemo.common.util.IdUtil().setIdGenerator(new com.aidemo.common.id.SnowflakeIdGenerator(0L, 0L));
        // 分享者上下文快照依赖网关下发的身份头，单测里用 MockServletRequest 提供
        org.springframework.mock.web.MockHttpServletRequest request =
                new org.springframework.mock.web.MockHttpServletRequest();
        request.addHeader("X-User-Id", "1");
        request.addHeader("X-Username", "admin");
        request.addHeader("X-Dept-Id", "2");
        request.addHeader("X-Forwarded-For", "127.0.0.1");
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(
                new org.springframework.web.context.request.ServletRequestAttributes(request));
        service = new LinkServiceImpl(linkMapper, panelGroupMapper, chartViewMapper,
                panelService, JsonMapperFactory.create(), redisTemplate);
    }

    @AfterEach
    void tearDown() {
        org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
    }

    private BiPanelLink validLink() {
        BiPanelLink link = new BiPanelLink();
        link.setId(9L);
        link.setPanelId(1L);
        link.setToken("tok");
        link.setValid(1);
        link.setEnablePwd(0);
        link.setExpireTime(LocalDateTime.now(TimeZones.CN).plusDays(1));
        link.setContextSnapshot("{\"userId\":\"1\"}");
        return link;
    }

    @Test
    @DisplayName("链接不存在：拒绝")
    void shouldRejectUnknownToken() {
        when(linkMapper.selectByToken("nope")).thenReturn(null);
        BusinessException ex = assertThrows(BusinessException.class, () -> service.viewByLinkId("nope", null));
        assertEquals("链接不存在", ex.getMessage());
    }

    @Test
    @DisplayName("已失效链接：拒绝，且不读取大屏")
    void shouldRejectInvalidLink() {
        BiPanelLink link = validLink();
        link.setValid(0);
        when(linkMapper.selectByToken("tok")).thenReturn(link);

        assertThrows(BusinessException.class, () -> service.viewByLinkId("tok", null));
        verify(panelGroupMapper, never()).selectById(anyLong());
    }

    @Test
    @DisplayName("链接过期：拒绝（缺 expireTime 也视为过期）")
    void shouldRejectExpiredLink() {
        BiPanelLink expired = validLink();
        expired.setExpireTime(LocalDateTime.now(TimeZones.CN).minusMinutes(1));
        when(linkMapper.selectByToken("tok")).thenReturn(expired);
        assertThrows(BusinessException.class, () -> service.viewByLinkId("tok", null));

        BiPanelLink noExpire = validLink();
        noExpire.setExpireTime(null);
        when(linkMapper.selectByToken("tok")).thenReturn(noExpire);
        assertThrows(BusinessException.class, () -> service.viewByLinkId("tok", null));
    }

    @Test
    @DisplayName("缺分享者上下文的历史链接：拒绝，避免越权读取他人数据")
    void shouldRejectLinkWithoutContextSnapshot() {
        BiPanelLink link = validLink();
        link.setContextSnapshot("  ");
        when(linkMapper.selectByToken("tok")).thenReturn(link);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.viewByLinkId("tok", null));
        assertTrue(ex.getMessage().contains("分享者上下文"));
    }

    @Test
    @DisplayName("密码错误达 5 次：直接锁定，不再校验密码")
    void shouldLockAfterTooManyFailures() {
        BiPanelLink link = validLink();
        link.setEnablePwd(1);
        link.setPwd("$2a$10$abcdefghijklmnopqrstuv");
        when(linkMapper.selectByToken("tok")).thenReturn(link);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get(anyString())).thenReturn("5");

        BusinessException ex = assertThrows(BusinessException.class, () -> service.viewByLinkId("tok", "12345678"));
        assertTrue(ex.getMessage().contains("次数过多"));
        verify(redisTemplate, never()).execute(any(RedisScript.class), anyList(), any());
    }

    @Test
    @DisplayName("密码错误：计数脚本被调用一次并抛错")
    void shouldCountFailureOnWrongPassword() {
        BiPanelLink link = validLink();
        link.setEnablePwd(1);
        link.setPwd("$2a$10$abcdefghijklmnopqrstuv");
        when(linkMapper.selectByToken("tok")).thenReturn(link);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get(anyString())).thenReturn(null);
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any())).thenReturn(1L);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.viewByLinkId("tok", "wrongpass"));
        assertEquals("密码错误", ex.getMessage());
        verify(redisTemplate).execute(any(RedisScript.class), anyList(), any());
        verify(redisTemplate, never()).delete(anyString());
    }

    @Test
    @DisplayName("密码正确：清零计数并返回大屏")
    void shouldClearCounterAndReturnPanelOnSuccess() {
        String raw = "correct-pwd-1";
        BiPanelLink link = validLink();
        link.setEnablePwd(1);
        link.setPwd(new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(raw));
        when(linkMapper.selectByToken("tok")).thenReturn(link);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get(anyString())).thenReturn("2");
        BiPanelGroup panel = new BiPanelGroup();
        panel.setId(1L);
        when(panelGroupMapper.selectById(1L)).thenReturn(panel);
        //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB mock 的 applyPublishedContent 返回默认空列表时本桩不被消费，lenient 化
        lenient().when(chartViewMapper.selectByPanelId(1L)).thenReturn(List.of());

        assertEquals(1L, service.viewByLinkId("tok", raw).getId());
        verify(redisTemplate).delete(anyString());
    }

    @Test
    @DisplayName("历史明文密码：校验通过后立刻升级为 BCrypt")
    void shouldUpgradePlaintextPassword() {
        BiPanelLink link = validLink();
        link.setEnablePwd(1);
        link.setPwd("plainPwd123");
        when(linkMapper.selectByToken("tok")).thenReturn(link);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        lenient().when(valueOperations.get(anyString())).thenReturn(null);
        BiPanelGroup panel = new BiPanelGroup();
        panel.setId(1L);
        when(panelGroupMapper.selectById(1L)).thenReturn(panel);
        //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB 同上：mock 面板服务短路实时图表查询时本桩不被消费
        lenient().when(chartViewMapper.selectByPanelId(1L)).thenReturn(List.of());

        service.viewByLinkId("tok", "plainPwd123");

        assertTrue(link.getPwd().startsWith("$2"), "明文密码应被就地升级为 BCrypt");
        verify(linkMapper).updateById(link);
    }

    @Test
    @DisplayName("创建链接：开启密码但密码不足 8 位被拒绝，不落库")
    void shouldRejectWeakPasswordOnCreate() {
        BiPanelGroup panel = new BiPanelGroup();
        panel.setId(1L);
        when(panelGroupMapper.selectById(1L)).thenReturn(panel);
        when(linkMapper.selectByPanelId(1L)).thenReturn(null);

        var request = new com.aidemo.api.bi.vo.LinkRequest();
        request.setEnablePwd(1);
        request.setPwd("123456");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getOrCreate(1L, request, "1", "admin", 1L, List.of("2"), "admin"));
        assertTrue(ex.getMessage().contains("8"), "实际提示: " + ex.getMessage());
        verify(linkMapper, never()).insert(any(BiPanelLink.class));
    }

    @Test
    @DisplayName("创建链接：过期天数超过 90 天被钳制，token 由服务端生成")
    void shouldClampExpireDaysAndGenerateOwnToken() {
        BiPanelGroup panel = new BiPanelGroup();
        panel.setId(1L);
        when(panelGroupMapper.selectById(1L)).thenReturn(panel);
        when(linkMapper.selectByPanelId(1L)).thenReturn(null);

        var request = new com.aidemo.api.bi.vo.LinkRequest();
        request.setEnablePwd(0);
        request.setExpireDays(3650);

        service.getOrCreate(1L, request, "1", "admin", 1L, List.of("2"), "admin");

        var captor = org.mockito.ArgumentCaptor.forClass(BiPanelLink.class);
        verify(linkMapper).insert(captor.capture());
        BiPanelLink saved = captor.getValue();
        assertTrue(saved.getExpireTime().isBefore(LocalDateTime.now(TimeZones.CN).plusDays(91)), "过期时间应被钳制在 90 天内");
        assertTrue(saved.getToken() != null && saved.getToken().length() >= 32, "token 应由服务端生成");
        assertTrue(saved.getPwd() == null, "关闭密码保护时不得残留密码");
    }

    // ═══ P0-1：公开链接铸造/改写前的归属校验 //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB ═══

    @Test
    @DisplayName("铸造/改写公开链接：非创建者且非 admin → 403，不落库不读大屏")
    void shouldRejectMintLinkWithoutPanelWriteAccess() {
        doThrow(new BusinessException(403, "仅大屏创建者可执行该操作"))
                .when(panelService).assureWriteAccess(1L, "mallory");

        var request = new com.aidemo.api.bi.vo.LinkRequest();
        request.setEnablePwd(0);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getOrCreate(1L, request, "2", "mallory", 1L, List.of("2"), "mallory"));
        assertEquals(403, ex.getCode());
        verify(linkMapper, never()).insert(any(BiPanelLink.class));
        verify(linkMapper, never()).updateById(any(BiPanelLink.class));
        verify(panelGroupMapper, never()).selectById(anyLong());
    }

    @Test
    @DisplayName("创建链接：铸造前以操作人身份调用大屏写权限校验")
    void shouldAssureWriteAccessBeforeMinting() {
        when(panelGroupMapper.selectById(1L)).thenReturn(new BiPanelGroup());
        when(linkMapper.selectByPanelId(1L)).thenReturn(null);

        var request = new com.aidemo.api.bi.vo.LinkRequest();
        request.setEnablePwd(0);

        service.getOrCreate(1L, request, "1", "op", 1L, List.of("2"), "op");

        verify(panelService).assureWriteAccess(1L, "op");
        verify(linkMapper).insert(any(BiPanelLink.class));
    }
}
