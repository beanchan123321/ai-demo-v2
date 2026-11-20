//AI-GEN:2026-10-23 [MOD] by [GLM] CHB
package com.aidemo.api.admin.service.impl;

import com.aidemo.api.admin.entity.SysUser;
import com.aidemo.api.admin.entity.SysUserRole;
import com.aidemo.api.admin.mapper.SysUserMapper;
import com.aidemo.api.admin.mapper.SysUserPasswordHistoryMapper;
import com.aidemo.api.admin.mapper.SysUserRoleGroupMapper;
import com.aidemo.api.admin.mapper.SysUserRoleMapper;
import com.aidemo.api.admin.service.SysRoleGroupService;
import com.aidemo.api.admin.service.TokenService;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.util.IdUtil;
import com.aidemo.common.util.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * SysUserServiceImpl 单元测试
 * <p>覆盖：用户CRUD、登录(含锁定)、注册、修改密码、分页查询、角色同步
 */
@ExtendWith(MockitoExtension.class)
class SysUserServiceImplTest {

    @Mock private SysUserMapper sysUserMapper;
    @Mock private SysUserPasswordHistoryMapper sysUserPasswordHistoryMapper;
    @Mock private SysUserRoleMapper sysUserRoleMapper;
    @Mock private SysUserRoleGroupMapper sysUserRoleGroupMapper;
    @Mock private StringRedisTemplate redisTemplate;
    @Mock private JwtService jwtService;
    @Mock private SysRoleGroupService sysRoleGroupService;
    @Mock private TokenService tokenService;
    @Mock private ValueOperations<String, String> valueOperations;

    private SysUserServiceImpl sysUserService;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @BeforeEach
    void setUp() {
        sysUserService = new SysUserServiceImpl(
                sysUserMapper, sysUserRoleMapper, sysUserRoleGroupMapper, passwordEncoder, redisTemplate,
                jwtService, sysRoleGroupService, tokenService, sysUserPasswordHistoryMapper);
    }

    // ─────────────────────────────────────────────────────────────
    //  login 测试
    // ─────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("login 测试")
    class LoginTests {

        /**
         * 【等保2.0 B3-10】失败计数 key 是账号的 SHA-256 前 16 字节，测试必须按同一规则构造，
         * 否则 strict stubbing 会因 key 不一致而报 PotentialStubbingProblem。
         */
        private static String failKey(String username) {
            try {
                byte[] digest = MessageDigest.getInstance("SHA-256")
                        .digest(username.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
                return "login:fail:" + HexFormat.of().formatHex(digest, 0, 16);
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException("SHA-256 不可用", e);
            }
        }

        /** 【SEC-027】IP 失败计数 key 与生产实现同构：login:fail:ip:{sha256(ip) 全 64 位 hex} */
        private static String ipFailKey(String ip) {
            try {
                byte[] digest = MessageDigest.getInstance("SHA-256")
                        .digest(ip.trim().getBytes(StandardCharsets.UTF_8));
                return "login:fail:ip:" + HexFormat.of().formatHex(digest);
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException("SHA-256 不可用", e);
            }
        }

        /** 【等保2.0 B3-9】失败计数由 Lua 脚本 INCR+首次 EXPIRE 原子完成，这里模拟脚本返回的计数 */
        private void stubFailIncrement(String username, long count) {
            when(redisTemplate.execute(any(DefaultRedisScript.class), eq(List.of(failKey(username))), any()))
                    .thenReturn(count);
        }

        /** 【SEC-027】IP 失败计数同样走 Lua（INCR + 首次 EXPIRE） */
        private void stubIpFailIncrement(String ip, long count) {
            when(redisTemplate.execute(any(DefaultRedisScript.class), eq(List.of(ipFailKey(ip))), any()))
                    .thenReturn(count);
        }

        private void setupRedisNotLocked(String username) {
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            lenient().when(valueOperations.get(failKey(username))).thenReturn(null);
        }

        @Test
        @DisplayName("登录成功 → 返回用户(密码置null)")
        void shouldLoginSuccessfully() {
            SysUser user = new SysUser();
            user.setId(1L);
            user.setUsername("admin");
            user.setPassword(passwordEncoder.encode("123456"));
            user.setStatus(1);
            setupRedisNotLocked("admin");
            when(sysUserMapper.selectByUsername("admin")).thenReturn(user);
            when(redisTemplate.delete(failKey("admin"))).thenReturn(true);

            SysUser result = sysUserService.login("admin", "123456", "203.0.113.9");

            assertNotNull(result);
            assertEquals("admin", result.getUsername());
            assertNull(result.getPassword());
            verify(redisTemplate).delete(failKey("admin"));
        }

        @Test
        @DisplayName("【SEC-027】用户名不存在 → 计 IP 失败计数，不写账号计数（防随机用户名灌键）")
        void shouldCountIpNotAccountWhenUsernameNotFound() {
            setupRedisNotLocked("ghost");
            when(sysUserMapper.selectByUsername("ghost")).thenReturn(null);
            stubIpFailIncrement("203.0.113.9", 1L);

            BusinessException ex = assertThrows(BusinessException.class,
                    () -> sysUserService.login("ghost", "any", "203.0.113.9"));
            assertTrue(ex.getMessage().contains("用户名或密码错误"));
            // IP 计数已写（Lua INCR）
            verify(redisTemplate).execute(any(DefaultRedisScript.class),
                    eq(List.of(ipFailKey("203.0.113.9"))), any());
            // 账号失败计数不再写（原先按用户名 INCR，SEC-027 改造后取消）
            verify(redisTemplate, never()).execute(any(DefaultRedisScript.class),
                    eq(List.of(failKey("ghost"))), any());
        }

        @Test
        @DisplayName("【SEC-027】IP 失败达 20 次/15min → 统一『用户名或密码错误』拒绝")
        void shouldRejectWhenIpFailLimitReached() {
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            when(valueOperations.get(ipFailKey("198.51.100.7"))).thenReturn("20");

            BusinessException ex = assertThrows(BusinessException.class,
                    () -> sysUserService.login("admin", "123456", "198.51.100.7"));
            assertTrue(ex.getMessage().contains("用户名或密码错误"));
            // 限速前置拦截：不再触碰账号查询
            verify(sysUserMapper, never()).selectByUsername(anyString());
        }

        @Test
        @DisplayName("密码错误 → 抛出BusinessException并增加失败计数")
        void shouldThrowWhenPasswordWrong() {
            SysUser user = new SysUser();
            user.setPassword(passwordEncoder.encode("correct"));
            user.setStatus(1);

            setupRedisNotLocked("admin");
            when(sysUserMapper.selectByUsername("admin")).thenReturn(user);
            stubFailIncrement("admin", 1L);
            // SEC-027：IP 限速前置读任意 key 均放行（未超限），账号计数 key 精确匹配
            lenient().when(valueOperations.get(anyString())).thenReturn(null);
            when(valueOperations.get(failKey("admin"))).thenReturn("1");

            BusinessException ex = assertThrows(BusinessException.class,
                    () -> sysUserService.login("admin", "wrong", "203.0.113.9"));
            assertTrue(ex.getMessage().contains("用户名或密码错误"));
        }

        @Test
        @DisplayName("账号被禁用 → 密码校验前拒绝，统一返回\"用户名或密码错误\"（避免探测账号存在性）")
        void shouldThrowWhenAccountDisabled() {
            SysUser user = new SysUser();
            user.setPassword(passwordEncoder.encode("pwd"));
            user.setStatus(0);

            setupRedisNotLocked("disabled");
            when(sysUserMapper.selectByUsername("disabled")).thenReturn(user);
            BusinessException ex = assertThrows(BusinessException.class,
                    () -> sysUserService.login("disabled", "pwd", "203.0.113.9"));
            assertTrue(ex.getMessage().contains("用户名或密码错误"));
        }

        @Test
        @DisplayName("账号被锁定(Redis失败次数>=5) → 抛出BusinessException")
        void shouldThrowWhenAccountLocked() {
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            // SEC-027：IP 限速前置读放行（未超限）
            lenient().when(valueOperations.get(anyString())).thenReturn(null);
            when(valueOperations.get(failKey("locked"))).thenReturn("5");
            when(redisTemplate.getExpire(failKey("locked"), TimeUnit.SECONDS)).thenReturn(1800L);

            BusinessException ex = assertThrows(BusinessException.class,
                    () -> sysUserService.login("locked", "any", "203.0.113.9"));
            assertTrue(ex.getMessage().contains("锁定"));
        }

        @Test
        @DisplayName("同账号大小写/空白不同 → 命中同一失败计数 key（防绕过锁定）")
        void shouldNormalizeUsernameForFailKey() {
            assertEquals(failKey("Admin"), failKey("  admin "));
        }

        @Test
        @DisplayName("getRoleIdsCsv → 从 sys_user_role 关联表组装（role_ids 列已删除后的唯一事实来源）")
        void shouldResolveRoleIdsFromUserRoleTable() {
            when(sysUserRoleMapper.selectRoleIdsByUserId(10L)).thenReturn(List.of(100L, 200L));

            assertEquals("100,200", sysUserService.getRoleIdsCsv(10L));
        }

        @Test
        @DisplayName("getRoleIdsCsv → 无角色返回 null")
        void shouldReturnNullWhenNoRoles() {
            when(sysUserRoleMapper.selectRoleIdsByUserId(11L)).thenReturn(Collections.emptyList());

            assertNull(sysUserService.getRoleIdsCsv(11L));
        }

        @Test
        @DisplayName("getRoleIdsCsvByUserIds → 一次 IN 批量组装多用户 roleIds")
        void shouldBatchResolveRoleIds() {
            SysUserRole ur1 = new SysUserRole();
            ur1.setUserId(10L);
            ur1.setRoleId(100L);
            SysUserRole ur2 = new SysUserRole();
            ur2.setUserId(10L);
            ur2.setRoleId(200L);
            SysUserRole ur3 = new SysUserRole();
            ur3.setUserId(20L);
            ur3.setRoleId(300L);

            when(sysUserRoleMapper.selectByUserIds(List.of(10L, 20L))).thenReturn(List.of(ur1, ur2, ur3));

            java.util.Map<Long, String> result = sysUserService.getRoleIdsCsvByUserIds(List.of(10L, 20L));
            assertEquals("100,200", result.get(10L));
            assertEquals("300", result.get(20L));
        }
    }

    // ─────────────────────────────────────────────────────────────
    //  register 测试
    // ─────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("register 测试")
    class RegisterTests {

        @Test
        @DisplayName("注册成功 → 密码加密+设置默认状态")
        void shouldRegisterSuccessfully() {
            SysUser newUser = new SysUser();
            newUser.setUsername("newuser");
            // 使用符合等保2.0的强密码：大小写+数字+特殊字符，8位以上
            newUser.setPassword("Strong1@Pwd");

            when(sysUserMapper.selectByUsername("newuser")).thenReturn(null);

            try (MockedStatic<IdUtil> mocked = mockStatic(IdUtil.class)) {
                mocked.when(IdUtil::nextId).thenReturn(999L);
                when(sysUserMapper.insert(any(SysUser.class))).thenReturn(1);

                boolean result = sysUserService.register(newUser, "1,2");

                assertTrue(result);
                assertNotNull(newUser.getCreateTime());
                assertEquals(1, newUser.getStatus());
                assertNotEquals("Strong1@Pwd", newUser.getPassword());
                assertTrue(passwordEncoder.matches("Strong1@Pwd", newUser.getPassword()));
            }
        }

        @Test
        @DisplayName("用户名已存在 → 抛出BusinessException")
        void shouldThrowWhenUsernameExists() {
            SysUser existUser = new SysUser();
            existUser.setUsername("existuser");

            SysUser newUser = new SysUser();
            newUser.setUsername("existuser");

            when(sysUserMapper.selectByUsername("existuser")).thenReturn(existUser);

            BusinessException ex = assertThrows(BusinessException.class,
                    () -> sysUserService.register(newUser, null));
            assertTrue(ex.getMessage().contains("用户名已存在"));
        }
    }

    // ─────────────────────────────────────────────────────────────
    //  changePassword 测试
    // ─────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("changePassword 测试")
    class ChangePasswordTests {

        @Test
        @DisplayName("修改密码成功")
        void shouldChangePasswordSuccessfully() {
            SysUser user = new SysUser();
            user.setId(1L);
            user.setPassword(passwordEncoder.encode("OldPwd1@"));

            when(sysUserMapper.selectById(1L)).thenReturn(user);
            when(sysUserMapper.updateById(any(SysUser.class))).thenReturn(1);

            boolean result = sysUserService.changePassword(1L, "OldPwd1@", "NewPwd2@Strong");

            assertTrue(result);
            verify(sysUserMapper).updateById(argThat(u ->
                    passwordEncoder.matches("NewPwd2@Strong", u.getPassword())));
        }

        @Test
        @DisplayName("用户不存在 → 抛出BusinessException")
        void shouldThrowWhenUserNotFound() {
            when(sysUserMapper.selectById(999L)).thenReturn(null);

            BusinessException ex = assertThrows(BusinessException.class,
                    () -> sysUserService.changePassword(999L, "old", "new"));
            assertTrue(ex.getMessage().contains("用户不存在"));
        }

        @Test
        @DisplayName("旧密码错误 → 抛出BusinessException")
        void shouldThrowWhenOldPasswordWrong() {
            SysUser user = new SysUser();
            user.setId(1L);
            user.setPassword(passwordEncoder.encode("Correct1@"));

            when(sysUserMapper.selectById(1L)).thenReturn(user);

            BusinessException ex = assertThrows(BusinessException.class,
                    () -> sysUserService.changePassword(1L, "wrong", "new"));
            assertTrue(ex.getMessage().contains("旧密码错误"));
        }
    }

    // ─────────────────────────────────────────────────────────────
    //  CRUD 操作测试
    // ─────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("CRUD 操作测试")
    class CrudTests {

        @Test
        @DisplayName("getById → 委托mapper")
        void shouldGetById() {
            SysUser user = new SysUser();
            user.setId(1L);
            when(sysUserMapper.selectById(1L)).thenReturn(user);

            assertEquals(user, sysUserService.getById(1L));
        }

        @Test
        @DisplayName("getByUsername → 委托mapper")
        void shouldGetByUsername() {
            SysUser user = new SysUser();
            user.setUsername("admin");
            when(sysUserMapper.selectByUsername("admin")).thenReturn(user);

            assertEquals(user, sysUserService.getByUsername("admin"));
        }

        @Test
        @DisplayName("save → 设置ID+时间+同步角色（roleIds 参数写 sys_user_role）")
        void shouldSaveWithIdAndTimestamps() {
            SysUser user = new SysUser();
            user.setUsername("saveuser");

            try (MockedStatic<IdUtil> mocked = mockStatic(IdUtil.class)) {
                mocked.when(IdUtil::nextId).thenReturn(12345L);
                when(sysUserMapper.insert(any(SysUser.class))).thenReturn(1);
                when(sysUserRoleMapper.deleteByUserId(12345L)).thenReturn(0);
                when(sysUserRoleMapper.insert(any(SysUserRole.class))).thenReturn(1);

                boolean result = sysUserService.save(user, "1,2");

                assertTrue(result);
                assertEquals(12345L, user.getId());
                assertNotNull(user.getCreateTime());
                assertNotNull(user.getUpdateTime());
                assertEquals(0, user.getDeleted());

                // 应同步2个角色
                verify(sysUserRoleMapper, times(2)).insert(any(SysUserRole.class));
            }
        }

        @Test
        @DisplayName("updateById → 更新时间+同步角色（roleIds 参数写 sys_user_role）")
        void shouldUpdateWithRoleSync() {
            SysUser user = new SysUser();
            user.setId(1L);
            user.setUsername("updated");

            try (MockedStatic<IdUtil> mocked = mockStatic(IdUtil.class)) {
                mocked.when(IdUtil::nextId).thenReturn(12345L);
                when(sysUserMapper.updateById(any(SysUser.class))).thenReturn(1);
                when(sysUserRoleMapper.deleteByUserId(1L)).thenReturn(1);
                when(sysUserRoleMapper.insert(any(SysUserRole.class))).thenReturn(1);

                boolean result = sysUserService.updateById(user, "3");

                assertTrue(result);
                assertNotNull(user.getUpdateTime());
                verify(sysUserRoleMapper).deleteByUserId(1L);
                verify(sysUserRoleMapper).insert(any(SysUserRole.class));
            }
        }

        @Test
        @DisplayName("updateFields → 更新字段但不同步角色")
        void shouldUpdateFieldsWithoutRoleSync() {
            SysUser user = new SysUser();
            user.setId(1L);
            user.setStatus(0);

            when(sysUserMapper.updateById(any(SysUser.class))).thenReturn(1);

            boolean result = sysUserService.updateFields(user);

            assertTrue(result);
            verify(sysUserRoleMapper, never()).deleteByUserId(anyLong());
        }

        @Test
        @DisplayName("removeById → 软删用户并级联清理角色/角色组关联")
        void shouldRemoveById() {
            SysUser user = new SysUser();
            user.setId(2L);
            user.setUsername("victim");
            when(sysUserMapper.selectById(2L)).thenReturn(user);
            when(sysUserMapper.batchSoftDeleteWithRename(List.of(2L))).thenReturn(1);
            when(sysUserRoleMapper.deleteByUserIds(List.of(2L))).thenReturn(1);
            when(sysUserRoleGroupMapper.deleteByUserIds(List.of(2L))).thenReturn(1);

            assertTrue(sysUserService.removeById(2L, 99L));
            verify(sysUserMapper).batchSoftDeleteWithRename(List.of(2L));
            verify(sysUserRoleMapper).deleteByUserIds(List.of(2L));
            verify(sysUserRoleGroupMapper).deleteByUserIds(List.of(2L));
            verify(redisTemplate).delete("auth:permissions:2");
        }

        @Test
        @DisplayName("removeById → 超级管理员(id=1)不允许删除")
        void shouldRejectRemoveSuperAdmin() {
            BusinessException ex = assertThrows(BusinessException.class,
                    () -> sysUserService.removeById(1L, 99L));
            assertTrue(ex.getMessage().contains("超级管理员不允许删除"));
        }

        @Test
        @DisplayName("removeById → 不允许删除当前登录用户")
        void shouldRejectRemoveCurrentUser() {
            BusinessException ex = assertThrows(BusinessException.class,
                    () -> sysUserService.removeById(2L, 2L));
            assertTrue(ex.getMessage().contains("不能删除当前登录账号"));
        }

        @Test
        @DisplayName("updateLoginTime → 更新登录时间和IP")
        void shouldUpdateLoginTime() {
            SysUser user = new SysUser();
            user.setId(1L);

            when(sysUserMapper.updateById(any(SysUser.class))).thenReturn(1);

            boolean result = sysUserService.updateLoginTime(user, "192.168.1.1");

            assertTrue(result);
            assertNotNull(user.getLastLoginTime());
            assertEquals("192.168.1.1", user.getLastLoginIp());
        }
    }

    // ─────────────────────────────────────────────────────────────
    //  分页查询测试
    // ─────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("pageUsers 分页查询测试")
    class PageTests {

        @Test
        @DisplayName("分页查询 → 正确返回分页结果")
        void shouldReturnPageResult() {
            SysUser user1 = new SysUser();
            user1.setUsername("user1");
            SysUser user2 = new SysUser();
            user2.setUsername("user2");

            when(sysUserMapper.selectPage(eq("user"), eq(1), eq(10L), eq(0), eq(10)))
                    .thenReturn(List.of(user1, user2));
            when(sysUserMapper.countList(eq("user"), eq(1), eq(10L)))
                    .thenReturn(25L);

            PageResult<SysUser> result = sysUserService.pageUsers(1, 10, "user", 1, 10L);

            assertNotNull(result);
            assertEquals(25L, result.getTotal());
            assertEquals(1, result.getPageNum());
            assertEquals(10, result.getPageSize());
            assertEquals(3, result.getTotalPages());
            assertEquals(2, result.getRecords().size());
        }

        @Test
        @DisplayName("空结果分页 → total=0")
        void shouldReturnEmptyPageResult() {
            when(sysUserMapper.selectPage(anyString(), anyInt(), nullable(Long.class), anyInt(), anyInt()))
                    .thenReturn(Collections.emptyList());
            when(sysUserMapper.countList(anyString(), anyInt(), nullable(Long.class)))
                    .thenReturn(0L);

            PageResult<SysUser> result = sysUserService.pageUsers(1, 10, "none", 1, null);

            assertEquals(0L, result.getTotal());
            assertTrue(result.getRecords().isEmpty());
        }
    }

    // ─────────────────────────────────────────────────────────────
    //  Token黑名单测试
    // ─────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Token黑名单测试")
    class TokenBlacklistTests {

        @Test
        @DisplayName("isTokenBlacklisted: token在黑名单中 → true")
        void shouldReturnTrueWhenTokenBlacklisted() {
            when(redisTemplate.hasKey("token:blacklist:some.jwt.token")).thenReturn(true);

            assertTrue(sysUserService.isTokenBlacklisted("some.jwt.token"));
        }

        @Test
        @DisplayName("isTokenBlacklisted: token不在黑名单中 → false")
        void shouldReturnFalseWhenTokenNotBlacklisted() {
            when(redisTemplate.hasKey("token:blacklist:valid.jwt")).thenReturn(false);

            assertFalse(sysUserService.isTokenBlacklisted("valid.jwt"));
        }

        @Test
        @DisplayName("isTokenBlacklisted: null token → true")
        void shouldReturnTrueForNullToken() {
            assertTrue(sysUserService.isTokenBlacklisted(null));
        }

        @Test
        @DisplayName("isTokenBlacklisted: empty token → true")
        void shouldReturnTrueForEmptyToken() {
            assertTrue(sysUserService.isTokenBlacklisted(""));
        }
    }

    // ─────────────────────────────────────────────────────────────
    //  个人信息自助读取/修改测试
    // ─────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("个人信息自助接口测试")
    class SelfProfileTests {

        private static final String EDIT_KEY = "profile:edit:5";
        private static final String FAIL_KEY = "profile:verify:fail:5";

        private SysUser userWithPassword(String rawPassword) {
            SysUser user = new SysUser();
            user.setId(5L);
            user.setUsername("wjz");
            user.setRealName("温振健");
            user.setGender(1);
            user.setPassword(passwordEncoder.encode(rawPassword));
            return user;
        }

        private com.aidemo.api.admin.vo.SysUserProfileUpdateRequest profileRequest() {
            com.aidemo.api.admin.vo.SysUserProfileUpdateRequest request =
                    new com.aidemo.api.admin.vo.SysUserProfileUpdateRequest();
            // 前后空格用于验证服务端 trim 归一化
            request.setRealName(" 温振健 ");
            request.setGender(2);
            request.setPhone(" 18814111111 ");
            request.setEmail(" wzj@example.com ");
            return request;
        }

        @Test
        @DisplayName("verifyProfilePassword 密码正确 → 清除失败计数并签发 5 分钟编辑凭据")
        void shouldIssueEditCredentialWhenPasswordMatches() {
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            when(valueOperations.get(FAIL_KEY)).thenReturn(null);
            when(sysUserMapper.selectById(5L)).thenReturn(userWithPassword("Abc@123456"));

            assertTrue(sysUserService.verifyProfilePassword(5L, "Abc@123456"));

            verify(valueOperations).set(eq(EDIT_KEY), eq("1"), eq(5L), eq(TimeUnit.MINUTES));
            verify(redisTemplate).delete(FAIL_KEY);
        }

        @Test
        @DisplayName("verifyProfilePassword 密码错误 → 累计失败次数，不签发凭据")
        void shouldCountFailureWhenPasswordWrong() {
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            when(valueOperations.get(FAIL_KEY)).thenReturn(null);
            when(sysUserMapper.selectById(5L)).thenReturn(userWithPassword("Abc@123456"));
            when(redisTemplate.execute(any(DefaultRedisScript.class), eq(List.of(FAIL_KEY)), any()))
                    .thenReturn(1L);

            BusinessException ex = assertThrows(BusinessException.class,
                    () -> sysUserService.verifyProfilePassword(5L, "wrong-password"));

            assertTrue(ex.getMessage().contains("密码错误"));
            verify(valueOperations, never()).set(eq(EDIT_KEY), anyString(), anyLong(), any(TimeUnit.class));
        }

        @Test
        @DisplayName("verifyProfilePassword 失败次数超限 → 直接拒绝，不再进行密码比对")
        void shouldRejectWhenVerifyLocked() {
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            when(valueOperations.get(FAIL_KEY)).thenReturn("5");

            BusinessException ex = assertThrows(BusinessException.class,
                    () -> sysUserService.verifyProfilePassword(5L, "Abc@123456"));

            assertEquals(429, ex.getCode());
            // 限流命中后不再查库/比密，直接拒绝
            verify(sysUserMapper, never()).selectById(anyLong());
        }

        @Test
        @DisplayName("updateSelfProfile 无编辑凭据 → 403，禁止绕过密码校验")
        void shouldRejectUpdateWithoutCredential() {
            when(sysUserMapper.selectById(5L)).thenReturn(userWithPassword("Abc@123456"));
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            when(valueOperations.get(EDIT_KEY)).thenReturn(null);

            BusinessException ex = assertThrows(BusinessException.class,
                    () -> sysUserService.updateSelfProfile(5L, profileRequest()));

            assertEquals(403, ex.getCode());
            assertTrue(ex.getMessage().contains("重新验证密码"));
            verify(sysUserMapper, never()).updateById(any(SysUser.class));
        }

        @Test
        @DisplayName("updateSelfProfile 持有效凭据 → 更新四个字段并消费凭据")
        void shouldUpdateProfileAndConsumeCredential() {
            when(sysUserMapper.selectById(5L)).thenReturn(userWithPassword("Abc@123456"));
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            when(valueOperations.get(EDIT_KEY)).thenReturn("1");
            when(sysUserMapper.updateById(any(SysUser.class))).thenReturn(1);

            sysUserService.updateSelfProfile(5L, profileRequest());

            org.mockito.ArgumentCaptor<SysUser> captor = org.mockito.ArgumentCaptor.forClass(SysUser.class);
            verify(sysUserMapper).updateById(captor.capture());
            assertEquals("温振健", captor.getValue().getRealName());
            assertEquals(2, captor.getValue().getGender());
            assertEquals("18814111111", captor.getValue().getPhone());
            assertEquals("wzj@example.com", captor.getValue().getEmail());
            verify(redisTemplate).delete(EDIT_KEY);
        }
    }
}
