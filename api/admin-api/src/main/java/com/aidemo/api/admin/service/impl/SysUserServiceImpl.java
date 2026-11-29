// Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN
// SEC-027 登录失败计数 DoS 防护：用户不存在分支不再写账号失败计数（防随机用户名灌满 Redis 失败计数键空间），改按客户端 IP 限速（login:fail:ip:{sha256(ip)}，20 次/15 分钟，超限统一"用户名或密码错误"拒绝）；存在用户保持原账号计数逻辑
package com.aidemo.api.admin.service.impl;

import com.aidemo.api.admin.entity.SysUser;
import com.aidemo.api.admin.entity.SysUserRole;
import com.aidemo.api.admin.mapper.SysUserMapper;
import com.aidemo.api.admin.mapper.SysUserRoleGroupMapper;
import com.aidemo.api.admin.mapper.SysUserRoleMapper;
import com.aidemo.api.admin.service.SysRoleGroupService;
import com.aidemo.api.admin.service.SysUserService;
import com.aidemo.api.admin.service.TokenService;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.PageResult;
import com.aidemo.api.admin.util.PasswordGenerator;
import com.aidemo.common.util.IdUtil;
import com.aidemo.common.util.JwtService;
import com.aidemo.common.util.PageBounds;
import com.aidemo.common.util.PasswordValidator;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import com.aidemo.common.util.TimeZones;
import com.aidemo.common.util.SqlLikeEscape;

/**
 * 后台管理员 Service 实现类
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysUserServiceImpl implements SysUserService {

    private final SysUserMapper sysUserMapper;
    private final SysUserRoleMapper sysUserRoleMapper;
    private final SysUserRoleGroupMapper sysUserRoleGroupMapper;
    private final BCryptPasswordEncoder passwordEncoder;
    private final StringRedisTemplate redisTemplate;
    private final JwtService jwtService;
    private final SysRoleGroupService sysRoleGroupService;
    private final TokenService tokenService;
    private final com.aidemo.api.admin.mapper.SysUserPasswordHistoryMapper passwordHistoryMapper;

    /** 用户权限快照 Redis key 前缀（与 TokenService 存储约定一致） */
    private static final String PERMISSION_CACHE_PREFIX = "auth:permissions:";

    /** 登录失败锁定 Redis key 前缀 */
    private static final String LOGIN_FAIL_PREFIX = "login:fail:";
    /** 最大连续登录失败次数 */
    private static final int MAX_LOGIN_FAIL_COUNT = 5;
    /** 账号锁定时长（分钟） */
    private static final long LOCK_DURATION_MINUTES = 30;
    /** 【SEC-027】IP 维度失败限速 Redis key 前缀 */
    private static final String LOGIN_FAIL_IP_PREFIX = "login:fail:ip:";
    /** 【SEC-027】单 IP 15 分钟窗口内最大登录失败尝试次数（用户不存在类失败计入） */
    private static final int MAX_LOGIN_FAIL_PER_IP = 20;
    /** 【SEC-027】IP 失败计数窗口（分钟），固定窗口不续期 */
    private static final long IP_FAIL_WINDOW_MINUTES = 15;

    /**
     * 【等保2.0 B3-9】失败计数原子化 + 固定窗口：INCR 与「首次失败才设置 TTL」放进同一段 Lua，
     * 消除 increment 成功、expire 失败导致 key 永不过期（账号被永久锁定）的窗口；
     * 且窗口从首次失败起算、后续失败不续期，避免攻击者持续试探使合法用户永远解不开锁。
     */
    private static final DefaultRedisScript<Long> LOGIN_FAIL_SCRIPT = new DefaultRedisScript<>(
            "local c = redis.call('incr', KEYS[1]) "
                    + "if c == 1 then redis.call('expire', KEYS[1], ARGV[1]) end "
                    + "return c", Long.class);
    /** Token黑名单 Redis key 前缀 */
    private static final String TOKEN_BLACKLIST_PREFIX = "token:blacklist:";
    /** 【等保2.0】历史密码保留数量：新密码不得与最近 N 次重复 // */
    private static final int PASSWORD_HISTORY_SIZE = 5;
    /** 个人信息自助修改：密码校验通过后签发的短时编辑凭据前缀（服务端持有，前端无法伪造） */
    private static final String PROFILE_EDIT_PREFIX = "profile:edit:";
    /** 编辑凭据有效期（分钟），超时后保存需重新校验密码 */
    private static final long PROFILE_EDIT_TTL_MINUTES = 5;
    /** 个人信息密码校验失败计数前缀：与登录锁定键分离，互不影响 */
    private static final String PROFILE_VERIFY_FAIL_PREFIX = "profile:verify:fail:";
    /** 固定窗口内允许的最大密码错误次数 */
    private static final int MAX_PROFILE_VERIFY_FAIL = 5;
    /** 个人信息密码校验失败计数窗口（分钟），固定窗口不续期 */
    private static final long PROFILE_VERIFY_FAIL_WINDOW_MINUTES = 15;
    // 【等保2.0 B3-3】分页硬上限统一收敛在 com.aidemo.common.util.PageBounds（pageSize 500 / pageNum 10 万）

    @Override
    public SysUser getById(Long id) {
        log.info("根据ID查询用户, id: {}", id);
        return sysUserMapper.selectById(id);
    }

    @Override
    public SysUser getByUsername(String username) {
        log.info("调用 getByUsername, username: {}", username);
        return sysUserMapper.selectByUsername(username);
    }

    @Override
    // Sonar S2229：register 自身标注 @Transactional，外部调用经 Spring 代理进入，事务在此生效；
    // 方法内部对 save(user, roleIds) 的调用是同类自调用（字节码等价 this.save），save 自身的
    // @Transactional 不生效，事务由 register 边界 + REQUIRED 传播保证回滚
    @Transactional(rollbackFor = Exception.class)
    public boolean register(SysUser user, String roleIds) {
        log.info("操作: 注册用户, username: {}", user.getUsername());

        // 检查用户名是否已存在
        SysUser existUser = this.getByUsername(user.getUsername());
        if (existUser != null) {
            throw new BusinessException("用户名已存在");
        }

        // 【等保2.0】密码复杂度校验
        if (StringUtils.hasText(user.getPassword())) {
            PasswordValidator.ValidationResult pwdResult = PasswordValidator.validate(user.getPassword());
            if (!pwdResult.isValid()) {
                throw new BusinessException(pwdResult.getMessage());
            }
        }

        // BCrypt 加密密码（strength=10）
        if (StringUtils.hasText(user.getPassword())) {
            user.setPassword(passwordEncoder.encode(user.getPassword()));
        }

        // 设置默认状态
        if (user.getStatus() == null) {
            user.setStatus(1);
        }

        // Sonar S2229：事务边界已上移到 register 的 @Transactional（外部调用经代理进入），
        // save 以 REQUIRED 传播加入同一事务；注意此处 save(user, roleIds) 是未加 this 的同类自调用，
        // 字节码与 this.save 等价，save 自身上的 @Transactional 并未生效
        boolean result = save(user, roleIds);
        log.info("注册用户结果: {}, username: {}", result ? "成功" : "失败", user.getUsername());
        return result;
    }

    @Override
    public boolean changePassword(Long userId, String oldPassword, String newPassword) {
        log.info("操作: 修改密码, userId: {}", userId);

        SysUser user = this.getById(userId);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }

        // 验证旧密码（BCrypt 匹配）
        if (!passwordEncoder.matches(oldPassword, user.getPassword())) {
            throw new BusinessException("旧密码错误");
        }

        // 【等保2.0】密码复杂度校验
        PasswordValidator.ValidationResult pwdResult = PasswordValidator.validate(newPassword);
        if (!pwdResult.isValid()) {
            throw new BusinessException(pwdResult.getMessage());
        }

        // 【等保2.0】历史密码不可重复：新密码不得与当前密码及最近 N 次使用的密码相同
        String oldHash = user.getPassword();
        assertPasswordNotReused(userId, newPassword, oldHash);

        // BCrypt 加密新密码
        String newHash = passwordEncoder.encode(newPassword);
        user.setPassword(newHash);
        // 密码已修改，解除强制改密
        // 修改密码后解除强制改密
        user.setPwdResetTime(LocalDateTime.now(TimeZones.CN));
        boolean result = this.updateFields(user);
        if (result) {
            recordPasswordHistory(userId, oldHash, newHash);
        }
        log.info("修改密码结果: {}, userId: {}", result ? "成功" : "失败", userId);
        return result;
    }

    /**
     * 【等保2.0】新密码与当前密码及最近 N 条历史哈希逐一 BCrypt 比对。
     * 首次改密前历史表为空，当前密码哈希单独参与比对，防止"改回旧密码"。
     */
    private void assertPasswordNotReused(Long userId, String newPassword, String currentHash) {
        if (currentHash != null && passwordEncoder.matches(newPassword, currentHash)) {
            throw new BusinessException("新密码不能与当前密码相同");
        }
        var history = passwordHistoryMapper.selectRecent(userId, PASSWORD_HISTORY_SIZE);
        for (var h : history) {
            if (passwordEncoder.matches(newPassword, h.getPassword())) {
                throw new BusinessException("新密码不能与最近使用过的 " + PASSWORD_HISTORY_SIZE + " 个密码相同");
            }
        }
    }

    /**
     * 【等保2.0】记录密码历史：首次记录时同步补记旧密码哈希（使"改回旧密码"在下一次也被拦截），
     * 每用户仅保留最近 N 条。
     */
    private void recordPasswordHistory(Long userId, String oldHash, String newHash) {
        try {
            if (oldHash != null && passwordHistoryMapper.countByUser(userId) == 0) {
                passwordHistoryMapper.insert(historyOf(userId, oldHash));
            }
            passwordHistoryMapper.insert(historyOf(userId, newHash));
            passwordHistoryMapper.deleteBeyond(userId, PASSWORD_HISTORY_SIZE);
        } catch (Exception e) {
            // 历史记录失败不阻断改密主流程（新密码已生效），记录告警供排查
            log.error("记录密码历史失败: userId={}, {}", userId, e.getMessage(), e);
        }
    }

    private static com.aidemo.api.admin.entity.SysUserPasswordHistory historyOf(Long userId, String hash) {
        com.aidemo.api.admin.entity.SysUserPasswordHistory h = new com.aidemo.api.admin.entity.SysUserPasswordHistory();
        h.setId(IdUtil.nextId());
        h.setUserId(userId);
        h.setPassword(hash);
        return h;
    }

    /**
     * 管理员重置密码（系统生成模式）：完整流程下沉到 Service（生成强随机密码 + 复杂度断言兜底 +
     * 撞历史自动重试 + BCrypt 加密 + 置空 pwdResetTime 强制改密 + 落库），返回明文供弹窗一次性展示
     * // 重置密码改系统生成，移除管理员输入路径（需求 2026-11-18）
     * 原
     */
    @Override
    public String resetPasswordWithGenerated(Long id) {
        log.info("操作: 重置密码(系统生成), userId: {}", id);
        SysUser user = this.getById(id);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }

        String oldHash = user.getPassword();
        // 系统生成 12 位强随机密码；撞当前密码/最近历史时自动重新生成（随机碰撞概率≈0，循环仅兜底）
        String plainPassword = null;
        for (int attempt = 0; attempt < 5; attempt++) {
            String candidate = PasswordGenerator.generate();
            try {
                assertPasswordNotReused(id, candidate, oldHash);
                plainPassword = candidate;
                break;
            } catch (BusinessException ignored) {
                // 撞历史：重新生成
            }
        }
        if (plainPassword == null) {
            throw new BusinessException("重置密码失败：密码生成异常，请重试");
        }

        // 【等保2.0】复杂度断言（防御式：生成器保证满足，校验兜底）
        PasswordValidator.ValidationResult pwdResult = PasswordValidator.validate(plainPassword);
        if (!pwdResult.isValid()) {
            throw new BusinessException(pwdResult.getMessage());
        }
        String newHash = passwordEncoder.encode(plainPassword);

        // 管理员重置密码后置空修改时间：下次登录强制修改密码。
        // pwd_reset_time 需写 NULL，动态 updateById 的 <if> 分支写不进 NULL，走专用 SQL
        boolean success = sysUserMapper.resetPassword(id, newHash) > 0;
        if (!success) {
            throw new BusinessException("重置密码失败");
        }
        recordPasswordHistory(id, oldHash, newHash);
        // 明文仅经返回值向管理员弹窗一次性展示；禁止打印到日志
        log.info("重置密码结果: 成功(系统生成), userId: {}", id);
        return plainPassword;
    }

    /**
     * 启用/禁用用户：流程下沉到 Service
     */
    @Override
    public void updateStatus(Long id, Integer status) {
        log.info("操作: 启用/禁用用户, id: {}, status: {}", id, status);
        SysUser user = this.getById(id);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        user.setStatus(status);
        boolean success = this.updateFields(user);
        if (!success) {
            throw new BusinessException("更新状态失败");
        }
        log.info("启用/禁用用户结果: 成功, id: {}, status: {}", id, status);
    }

    @Override
    public SysUser login(String username, String password, String clientIp) {
        log.info("调用 login, username: {}", username);

        // 【SEC-027】IP 维度限速前置：单 IP 在 15 分钟窗口内失败尝试（用户不存在类）达 20 次即拒绝，
        // 阻断"随机用户名刷失败计数灌满 Redis 键空间"的 DoS 面；文案与账号不存在统一，不泄露限速状态
        checkIpFailLimit(clientIp);

        // 检查账号是否被锁定
        String lockKey = loginFailKey(username);
        String failCountStr = redisTemplate.opsForValue().get(lockKey);
        if (failCountStr != null) {
            int failCount = Integer.parseInt(failCountStr);
            if (failCount >= MAX_LOGIN_FAIL_COUNT) {
                Long ttlSeconds = redisTemplate.getExpire(lockKey, TimeUnit.SECONDS);
                long remainMinutes = ttlSeconds != null ? (ttlSeconds + 59) / 60 : LOCK_DURATION_MINUTES;
                log.warn("登录失败锁定: 用户 {} 已连续失败 {} 次，账号已锁定，剩余约 {} 分钟",
                        username, failCount, remainMinutes);
                throw new BusinessException("账号已被锁定，请" + remainMinutes + "分钟后重试");
            }
        }

        // 查询用户
        SysUser user = this.getByUsername(username);
        if (user == null) {
            // 【SEC-027】用户不存在不计账号失败计数（原先按用户名 INCR 会被随机用户名无限放大），
            // 改计 IP 维度：同 IP 15 分钟窗口 20 次后由 checkIpFailLimit 统一拒绝
            incrementIpFailCount(clientIp);
            log.warn("登录失败: 用户名不存在, username: {}", username);
            throw new BusinessException("用户名或密码错误");
        }

        // 先检查用户状态再验密码：禁用账号不进入密码校验，且错误文案与账号不存在保持一致，
        // 避免通过差异化报错探测账号存在性（密码比对前直接拒绝，也不产生失败计数）
        if (user.getStatus() != null && user.getStatus() == 0) {
            log.warn("登录失败: 账号已禁用, username: {}", username);
            throw new BusinessException("用户名或密码错误");
        }

        // BCrypt 验证密码
        if (!passwordEncoder.matches(password, user.getPassword())) {
            incrementLoginFailCount(username);
            int currentFails = getLoginFailCount(username);
            int remainingAttempts = MAX_LOGIN_FAIL_COUNT - currentFails;
            log.warn("登录失败: 密码错误, username: {}, 连续失败次数: {}, 剩余尝试次数: {}",
                    username, currentFails, Math.max(0, remainingAttempts));
            if (remainingAttempts <= 0) {
                throw new BusinessException("密码错误次数过多，账号已被锁定，请" + LOCK_DURATION_MINUTES + "分钟后重试");
            }
            // SEC-002 用户名枚举：存在/不存在/禁用用户统一返回
            // 「用户名或密码错误」（计数细节仅留日志），消除差异化响应构成的账号探测通道
            throw new BusinessException("用户名或密码错误");
        }

        // 登录成功，清除失败计数
        clearLoginFailCount(username);

        // 不返回密码
        user.setPassword(null);
        log.info("登录成功, username: {}", username);
        return user;
    }

    /**
     * 查询用户角色ID列表(逗号分隔)。sys_user_role 是唯一事实来源（原 sys_user.role_ids 冗余列已删除）。
     */
    @Override
    public String getRoleIdsCsv(Long userId) {
        if (userId == null) {
            return null;
        }
        List<Long> roleIds = sysUserRoleMapper.selectRoleIdsByUserId(userId);
        if (roleIds == null || roleIds.isEmpty()) {
            return null;
        }
        return roleIds.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    /**
     * 批量查询用户角色ID列表(逗号分隔)，列表页回填 VO.roleIds 用，一次 IN 查询避免逐行 N+1。
     */
    @Override
    public java.util.Map<Long, String> getRoleIdsCsvByUserIds(java.util.List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return java.util.Map.of();
        }
        List<SysUserRole> userRoles = sysUserRoleMapper.selectByUserIds(userIds);
        java.util.Map<Long, String> result = new java.util.HashMap<>();
        for (SysUserRole userRole : userRoles) {
            if (userRole.getUserId() == null || userRole.getRoleId() == null) {
                continue;
            }
            result.merge(userRole.getUserId(), String.valueOf(userRole.getRoleId()), (a, b) -> a + "," + b);
        }
        return result;
    }

    /**
     * 【等保2.0】退出登录 - Access Token 加入黑名单使其立即失效；
     * 同时注销 Refresh Token（body 提供则按 token 精确注销；解析出 userId 则按反向索引注销该用户全部 token）并清除权限缓存
     *
     * @param token        JWT access token
     * @param refreshToken 前端登出回传的 refresh token（可选）
     */
    @Override
    public void logout(String token, String refreshToken) {
        // 1. 前端提供了 refreshToken 时，无论 access token 状态如何都先精确注销它
        if (refreshToken != null && !refreshToken.isBlank()) {
            tokenService.invalidateRefreshToken(refreshToken);
        }

        if (token == null || token.isEmpty()) {
            log.warn("登出失败: token为空");
            return;
        }

        // 解析JWT获取过期时间
        Claims claims = jwtService.validateToken(token);
        if (claims == null) {
            log.warn("登出: token已无效，无需加入黑名单");
            return;
        }

        // Sonar S2143：java.util.Date 改 java.time.Instant（jjwt API 返回值即刻转换，语义不变）
        Instant expiration = claims.getExpiration() != null ? claims.getExpiration().toInstant() : null;
        if (expiration == null) {
            log.warn("登出: token无过期时间");
            return;
        }

        // 计算Token剩余有效期（秒）
        long remainingSeconds = (expiration.toEpochMilli() - System.currentTimeMillis()) / 1000;
        if (remainingSeconds <= 0) {
            log.debug("登出: token已过期，无需加入黑名单");
            return;
        }

        // 将token加入Redis黑名单，TTL = 剩余有效期
        String blacklistKey = TOKEN_BLACKLIST_PREFIX + token;
        redisTemplate.opsForValue().set(blacklistKey, "1", remainingSeconds, TimeUnit.SECONDS);
        log.info("Token已加入黑名单，剩余有效期: {}秒", remainingSeconds);

        // 同时清除该用户的权限缓存（可选，增强安全性）
        Long userId = jwtService.getUserId(claims);
        if (userId != null) {
            String permKey = PERMISSION_CACHE_PREFIX + userId;
            redisTemplate.delete(permKey);
            log.debug("已清除用户 {} 的权限缓存", userId);
            // 【等保2.0】登出同时吊销该用户全部 Refresh Token，防止登出后凭 7 天有效期的
            // Refresh Token 继续换取新 Access Token
            tokenService.invalidateUserRefreshTokens(userId);
        }
    }

    /**
     * 【等保2.0】检查Token是否在黑名单中
     *
     * @param token JWT token
     * @return true=在黑名单中（已注销）
     */
    public boolean isTokenBlacklisted(String token) {
        if (token == null || token.isEmpty()) {
            return true;
        }
        String blacklistKey = TOKEN_BLACKLIST_PREFIX + token;
        return Boolean.TRUE.equals(redisTemplate.hasKey(blacklistKey));
    }

    /**
     * 增加登录失败计数。
     * 【等保2.0 B3-9】INCR 与 TTL 在 Lua 中原子完成，窗口从首次失败起算不续期：
     * 既不会因 increment/expire 之间异常让 key 永不过期（永久锁定），
     * 也不会被攻击者持续失败无限续期而拖住合法用户解锁。
     */
    private void incrementLoginFailCount(String username) {
        String lockKey = loginFailKey(username);
        Long newCount = redisTemplate.execute(LOGIN_FAIL_SCRIPT, List.of(lockKey),
                String.valueOf(LOCK_DURATION_MINUTES * 60));
        log.debug("登录失败计数增加: key={}, count={}", lockKey, newCount);
    }

    /**
     * 获取当前登录失败次数
     */
    private int getLoginFailCount(String username) {
        String lockKey = loginFailKey(username);
        String countStr = redisTemplate.opsForValue().get(lockKey);
        return countStr != null ? Integer.parseInt(countStr) : 0;
    }

    /**
     * 登录成功后清除失败计数
     */
    private void clearLoginFailCount(String username) {
        String lockKey = loginFailKey(username);
        redisTemplate.delete(lockKey);
        log.debug("登录成功，已清除失败计数: key={}", lockKey);
    }

    /**
     * 【等保2.0 B3-10】失败计数 key 使用账号哈希而非明文用户名：
     * Redis 被非授权访问、KEYS/SCAN 或慢日志回放时，不会直接泄露可登录的管理员账号清单。
     * 账号先 trim + 小写归一，避免 Admin/admin 各记一份计数绕过锁定。
     */
    private static String loginFailKey(String username) {
        String normalized = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(normalized.getBytes(StandardCharsets.UTF_8));
            return LOGIN_FAIL_PREFIX + HexFormat.of().formatHex(digest, 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new BusinessException("SHA-256 algorithm not available", e);
        }
    }

    /**
     * 【SEC-027】检查 IP 维度登录失败限速：窗口内失败次数达上限即拒绝。
     * 复用账号统一的"用户名或密码错误"文案（不泄露限速状态，防探测），
     * 窗口固定 15 分钟不续期，期满自然解除。
     */
    private void checkIpFailLimit(String clientIp) {
        if (clientIp == null || clientIp.isBlank()) {
            return;
        }
        String ipKey = ipFailKey(clientIp);
        String countStr = redisTemplate.opsForValue().get(ipKey);
        if (countStr != null) {
            try {
                if (Integer.parseInt(countStr) >= MAX_LOGIN_FAIL_PER_IP) {
                    log.warn("登录失败限速: IP 失败计数达 {} 次（窗口 {} 分钟），拒绝后续尝试",
                            MAX_LOGIN_FAIL_PER_IP, IP_FAIL_WINDOW_MINUTES);
                    throw new BusinessException("用户名或密码错误");
                }
            } catch (NumberFormatException e) {
                log.warn("IP 失败计数值非法，按 0 处理: key={}", ipKey);
            }
        }
    }

    /**
     * 【SEC-027】增加 IP 维度失败计数：与账号计数同款 Lua（INCR + 首次 EXPIRE 原子），
     * 窗口自首次失败起算不续期。IP 为空（解析失败）时跳过，不阻断登录主流程。
     */
    private void incrementIpFailCount(String clientIp) {
        if (clientIp == null || clientIp.isBlank()) {
            return;
        }
        String ipKey = ipFailKey(clientIp);
        Long newCount = redisTemplate.execute(LOGIN_FAIL_SCRIPT, List.of(ipKey),
                String.valueOf(IP_FAIL_WINDOW_MINUTES * 60));
        log.debug("IP 登录失败计数增加: count={}", newCount);
    }

    /**
     * 【SEC-027】IP 失败计数 key：login:fail:ip:{sha256(ip)}。
     * IP 属低熵个人信息，哈希后落 Redis 避免明文 IP 直接暴露在键空间/慢日志中。
     */
    private static String ipFailKey(String ip) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(ip.trim().getBytes(StandardCharsets.UTF_8));
            return LOGIN_FAIL_IP_PREFIX + HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new BusinessException("SHA-256 algorithm not available", e);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean save(SysUser user, String roleIds) {
        log.info("操作: 保存用户, username: {}", user.getUsername());
        user.setId(IdUtil.nextId());
        if (user.getDeleted() == null) {
            user.setDeleted(0);
        }
        LocalDateTime now = LocalDateTime.now(TimeZones.CN);
        user.setCreateTime(now);
        user.setUpdateTime(now);
        boolean result = sysUserMapper.insert(user) > 0;

        // 同步 sys_user_role 关联表（roleIds 为 VO 契约字段，不再落 sys_user.role_ids 列）
        if (result && roleIds != null) {
            syncUserRoles(user.getId(), roleIds);
        }

        // 同步 sys_user_role_group 关联表
        // 同步角色组关联
        if (result && user.getGroupIds() != null) {
            sysRoleGroupService.syncUserGroups(user.getId(), parseIds(user.getGroupIds()));
        }

        log.info("保存用户结果: {}, id: {}", result ? "成功" : "失败", user.getId());
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateById(SysUser user, String roleIds) {
        log.info("操作: 更新用户, id: {}, username: {}", user.getId(), user.getUsername());
        user.setUpdateTime(LocalDateTime.now(TimeZones.CN));
        boolean result = sysUserMapper.updateById(user) > 0;

        // 同步 sys_user_role 关联表（roleIds 为 VO 契约字段，不再落 sys_user.role_ids 列）
        if (roleIds != null) {
            syncUserRoles(user.getId(), roleIds);
        }

        // 同步 sys_user_role_group 关联表（syncUserGroups 内含权限缓存失效）
        // 同步角色组关联
        if (user.getGroupIds() != null) {
            sysRoleGroupService.syncUserGroups(user.getId(), parseIds(user.getGroupIds()));
        }

        log.info("更新用户结果: {}, id: {}", result ? "成功" : "失败", user.getId());
        return result;
    }

    @Override
    public boolean updateFields(SysUser user) {
        log.info("操作: 更新用户字段(不同步角色), id: {}", user.getId());
        user.setUpdateTime(LocalDateTime.now(TimeZones.CN));
        boolean result = sysUserMapper.updateById(user) > 0;
        log.info("更新用户字段结果: {}, id: {}", result ? "成功" : "失败", user.getId());
        return result;
    }

    // ── 个人信息自助读取/修改（仅本人；身份取自网关签名头 X-User-Id） ──────────────

    @Override
    public SysUser getSelfProfile(Long userId) {
        return requireSelf(userId);
    }

    @Override
    public boolean verifyProfilePassword(Long userId, String password) {
        if (userId == null) {
            throw new BusinessException(401, "未登录或缺少用户身份");
        }
        String failKey = PROFILE_VERIFY_FAIL_PREFIX + userId;
        // 先看是否已被限流：超限期间不再做 BCrypt 比对，避免被当作密码爆破通道
        String failCount = redisTemplate.opsForValue().get(failKey);
        if (failCount != null) {
            try {
                if (Long.parseLong(failCount) >= MAX_PROFILE_VERIFY_FAIL) {
                    throw new BusinessException(429, "密码错误次数过多，请15分钟后再试");
                }
            } catch (NumberFormatException e) {
                // 计数键脏数据按未锁定处理，下一次失败会重新累计
                redisTemplate.delete(failKey);
            }
        }
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        // 密码明文一律不入日志，只记录结果与用户标识
        if (password == null || !passwordEncoder.matches(password, user.getPassword())) {
            redisTemplate.execute(LOGIN_FAIL_SCRIPT, List.of(failKey),
                    String.valueOf(PROFILE_VERIFY_FAIL_WINDOW_MINUTES * 60));
            log.warn("个人信息修改密码校验失败: userId={}", userId);
            throw new BusinessException("密码错误，请重新输入");
        }
        redisTemplate.delete(failKey);
        // 校验通过才签发短时编辑凭据：保存资料时校验凭据存在即可，无需再次传密码
        redisTemplate.opsForValue().set(PROFILE_EDIT_PREFIX + userId, "1",
                PROFILE_EDIT_TTL_MINUTES, TimeUnit.MINUTES);
        log.info("个人信息修改密码校验通过: userId={}", userId);
        return true;
    }

    @Override
    public void updateSelfProfile(Long userId, com.aidemo.api.admin.vo.SysUserProfileUpdateRequest request) {
        requireSelf(userId);
        String editKey = PROFILE_EDIT_PREFIX + userId;
        if (redisTemplate.opsForValue().get(editKey) == null) {
            // 凭据不存在 = 未校验密码 / 已过期 / 已被前一次保存消费
            throw new BusinessException(403, "密码校验已失效，请重新验证密码");
        }
        SysUser update = new SysUser();
        update.setId(userId);
        update.setRealName(request.getRealName().trim());
        update.setGender(request.getGender());
        // 手机号/邮箱允许留空：统一落空串，updateById 对非 null 字段生成 set 子句，可真正清空
        update.setPhone(normalizeContact(request.getPhone()));
        update.setEmail(normalizeContact(request.getEmail()));
        // 内容与库内完全一致时受影响行数为 0，不算失败，仅记录
        if (!updateFields(update)) {
            log.info("本人资料无实际变化, userId={}", userId);
        }
        // 凭据一次性消费：修改成功后需重新校验密码才能再次编辑
        redisTemplate.delete(editKey);
        log.info("本人资料更新成功, userId={}", userId);
    }

    /** 本人资料读取/修改的前置校验：必须有登录身份且账号仍存在 */
    private SysUser requireSelf(Long userId) {
        if (userId == null) {
            throw new BusinessException(401, "未登录或缺少用户身份");
        }
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        return user;
    }

    /** 联系方式归一化：null 统一落空串（= 清空），其余去除首尾空白 */
    private static String normalizeContact(String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * 同步用户角色关系到 sys_user_role 关联表
     */
    private void syncUserRoles(Long userId, String roleIds) {
        // 删除原有的角色关联
        sysUserRoleMapper.deleteByUserId(userId);

        // 插入新的角色关联（去重：sys_user_role 有 (user_id, role_id) 唯一键，重复 ID 会撞唯一键）
        if (roleIds != null && !roleIds.trim().isEmpty()) {
            Set<Long> distinctRoleIds = new LinkedHashSet<>(parseIds(roleIds));
            for (Long roleId : distinctRoleIds) {
                SysUserRole userRole = new SysUserRole();
                userRole.setId(IdUtil.nextId());
                userRole.setUserId(userId);
                userRole.setRoleId(roleId);
                sysUserRoleMapper.insert(userRole);
            }
        }
        // TC-0026：角色改绑后必须失效权限快照（auth:permissions:{userId}，TTL 7 天），
        // 否则旧快照在重新登录前持续生效，切角色后 apiPaths/菜单/权限码纹丝不动（角色组路径 syncUserGroups 已有同款失效）
        redisTemplate.delete(PERMISSION_CACHE_PREFIX + userId);
    }

    /**
     * 解析逗号分隔的ID串为Long列表（忽略非法项）
     */
    private List<Long> parseIds(String ids) {
        List<Long> result = new java.util.ArrayList<>();
        if (ids != null && !ids.trim().isEmpty()) {
            for (String idStr : ids.split(",")) {
                appendParsedId(result, idStr);
            }
        }
        return result;
    }

    /** 解析单个 ID 并追加到结果集（S134 收口：嵌套 4→2，空段与非法项静默忽略） */
    private void appendParsedId(List<Long> result, String idStr) {
        String trimmed = idStr.trim();
        if (trimmed.isEmpty()) {
            return;
        }
        try {
            result.add(Long.valueOf(trimmed));
        } catch (NumberFormatException e) {
            log.warn("解析ID失败, 忽略无效ID: {}", trimmed);
        }
    }

    /**
     * 删除用户（逻辑删，级联清理角色/角色组关联），内置超管与当前登录用户保护。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean removeById(Long id, Long currentUserId) {
        log.info("操作: 删除用户, id: {}", id);
        checkDeleteAllowed(List.of(id), currentUserId);

        SysUser user = this.getById(id);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }

        boolean result = doRemoveUsers(List.of(id)) > 0;
        log.info("删除用户结果: {}, id: {}", result ? "成功" : "失败", id);
        return result;
    }

    @Override
    public PageResult<SysUser> pageUsers(Integer pageNum, Integer pageSize, String username, Integer status, Long departmentId) {
        log.info("分页查询用户, pageNum: {}, pageSize: {}, username: {}, status: {}, departmentId: {}",
                pageNum, pageSize, username, status, departmentId);
        // 【等保2.0 B3-3】统一走 PageBounds：pageSize 上限 500、offset 用 long 计算防溢出
        int pn = PageBounds.safePageNum(pageNum);
        int ps = PageBounds.safePageSize(pageSize);
        int offset = PageBounds.safeOffset(pn, ps);
        // COD-SQL-04：LIKE 模糊字段预转义（%/_/反斜杠 按字面匹配，XML 已配 ESCAPE）
        String escUsername = SqlLikeEscape.escape(username);
        List<SysUser> records = sysUserMapper.selectPage(escUsername, status, departmentId, offset, ps);
        long total = sysUserMapper.countList(escUsername, status, departmentId);

        return PageResult.of(records, total, pn, ps);
    }

    @Override
    public boolean updateLoginTime(SysUser user, String ip) {
        log.info("更新最后登录信息, userId: {}, ip: {}", user.getId(), ip);
        user.setLastLoginTime(LocalDateTime.now(TimeZones.CN));
        user.setLastLoginIp(ip);
        boolean result = sysUserMapper.updateById(user) > 0;
        log.debug("最后登录信息更新结果: {}, userId: {}", result, user.getId());
        return result;
    }

    @Override
    public boolean isGuideCompleted(Long userId) {
        SysUser user = this.getById(userId);
        return user != null && user.getGuideCompletedTime() != null;
    }

    /**
     * 批量删除用户（逻辑删）：拒绝删除超级管理员与当前登录用户；
     * 批量 UPDATE 一次完成软删 + username 改写，级联清理关联表，消除循环 N+1。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int batchDelete(java.util.List<Long> ids, Long currentUserId) {
        if (ids == null || ids.isEmpty()) {
            throw new BusinessException("请选择要删除的用户");
        }
        checkDeleteAllowed(ids, currentUserId);

        Set<Long> distinctIds = new LinkedHashSet<>(ids);
        int count = doRemoveUsers(List.copyOf(distinctIds));
        log.info("批量删除用户完成, 请求数={}, 成功数={}", ids.size(), count);
        return count;
    }

    /**
     * 删除保护校验：不能删除超级管理员(id=1)、不能删除当前登录用户
     */
    private static void checkDeleteAllowed(java.util.List<Long> ids, Long currentUserId) {
        if (ids.contains(1L)) {
            throw new BusinessException("超级管理员不允许删除");
        }
        if (currentUserId != null && ids.contains(currentUserId)) {
            throw new BusinessException("不能删除当前登录账号");
        }
    }

    /**
     * 执行批量软删（改写 username 释放唯一索引）并级联清理角色/角色组关联与权限缓存。
     * 仅处理未删除用户，返回实际删除条数。
     */
    private int doRemoveUsers(List<Long> ids) {
        int count = sysUserMapper.batchSoftDeleteWithRename(ids);
        if (count > 0) {
            // 级联清理 sys_user_role / sys_user_role_group 关联（批量两条语句）
            sysUserRoleMapper.deleteByUserIds(ids);
            sysUserRoleGroupMapper.deleteByUserIds(ids);
            // 失效被删用户的权限缓存，避免已删用户仍凭快照权限访问
            for (Long userId : ids) {
                redisTemplate.delete(PERMISSION_CACHE_PREFIX + userId);
            }
        }
        return count;
    }

    @Override
    // Sonar S2229：completeGuide 自身标注 @Transactional，外部调用经 Spring 代理进入，事务在此生效；
    // 方法内部对 updateById(user, null) 的调用是同类自调用（字节码等价 this.updateById），
    // updateById 自身的 @Transactional 不生效，事务由 completeGuide 边界 + REQUIRED 传播保证回滚
    @Transactional(rollbackFor = Exception.class)
    public void completeGuide(Long userId) {
        SysUser user = this.getById(userId);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        if (user.getGuideCompletedTime() == null) {
            user.setGuideCompletedTime(java.time.LocalDateTime.now(TimeZones.CN));
            // roleIds 传 null：引导标记不触碰角色关联
            // Sonar S2229：事务边界由 completeGuide 的 @Transactional 提供（外部调用经代理进入），
            // updateById 以 REQUIRED 传播加入同一事务；此处 updateById(user, null) 是未加 this 的
            // 同类自调用，字节码与 this.updateById 等价，updateById 自身上的 @Transactional 并未生效
            updateById(user, null);
            log.info("新人引导完成标记已写入, userId: {}", userId);
        }
    }
}
