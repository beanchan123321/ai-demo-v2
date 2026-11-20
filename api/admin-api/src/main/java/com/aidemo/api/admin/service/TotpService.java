//@AI-GEN:2026-10-24 [NEW] by [GLM] CHB
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 评审缺陷修复：①bind 已启用用户禁止重绑降级（COD-AUTH-02）②verifyPlain 加 Redis 失败计数节流（5 次/30 分钟窗口锁定 15 分钟）与同窗重放拦截（COD-AUTH-05）
package com.aidemo.api.admin.service;

import com.aidemo.api.admin.entity.SysUser;
import com.aidemo.api.admin.mapper.SysUserMapper;
import com.aidemo.api.admin.util.TotpUtil;
import com.aidemo.common.config.SecurityProperties;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.Sm4Util;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * TOTP 双因素认证服务。
 * 【等保2.0 三级】身份鉴别要求两种以上鉴别技术：登录口令 + 动态口令。
 *
 * 密钥以 SM4 加密落库（复用环境变量 SM4_KEY）；两步登录的第一步（口令通过后）
 * 不签发任何 token，只发 5 分钟一次性 preAuthToken，第二步动态码校验通过才完成登录。
 *
 * <p>【2026-11-15 FIX】动态码校验统一走 {@link #verifyPlain}（登录第二步/enable/disable/step-up 共用），
 * 内置两类防护（COD-AUTH-05）：
 * <ul>
 *   <li>节流：Redis 失败计数 {@code totp:attempts:{userId}}（30 分钟窗口），5 次失败置
 *       {@code totp:lock:{userId}} 锁定 15 分钟，期间明确报"尝试次数过多"；成功即清零。</li>
 *   <li>重放：成功验证的命中的时间步写入 Redis SET {@code totp:used-step:{userId}}（TTL≈90s，
 *       覆盖 ±1 窗口共 3 个 30s 步长），同窗口内同一 6 位码再次提交即拒绝（SADD 原子判重）。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TotpService {

    /** 两步登录 preAuthToken 的 Redis 前缀 */
    private static final String PRE_AUTH_PREFIX = "auth:pre-totp:";
    /** preAuthToken 有效期（秒）：足够用户打开验证器输入动态码 */
    private static final long PRE_AUTH_TTL_SECONDS = 300;

    /** 【2026-11-15 FIX】动态码失败计数 Redis key 前缀（30 分钟滑动窗口由首次失败起算） */
    private static final String ATTEMPTS_PREFIX = "totp:attempts:";
    /** 【2026-11-15 FIX】动态码锁定 Redis key 前缀（达上限后置位，15 分钟自动解除） */
    private static final String LOCK_PREFIX = "totp:lock:";
    /** 【2026-11-15 FIX】已使用时间步（重放拦截）Redis SET key 前缀 */
    private static final String USED_STEP_PREFIX = "totp:used-step:";
    /** 【2026-11-15 FIX】失败计数窗口内最大尝试次数（达上限锁定） */
    private static final int MAX_VERIFY_ATTEMPTS = 5;
    /** 【2026-11-15 FIX】失败计数窗口（秒）= 30 分钟 */
    private static final long ATTEMPT_WINDOW_SECONDS = 1800;
    /** 【2026-11-15 FIX】锁定时长（秒）= 15 分钟 */
    private static final long LOCK_SECONDS = 900;
    /** 【2026-11-15 FIX】已使用时间步保留时长（秒）≈3 个步长窗口，覆盖 ±1 窗口重放面 */
    private static final long USED_STEP_TTL_SECONDS = 90;

    /**
     * 【2026-11-15 FIX】INCR 与「首次失败才设置 TTL」原子完成（与 SysUserServiceImpl 登录失败计数同款 Lua），
     * 避免 increment 成功而 expire 失败导致 key 永不过期。
     */
    private static final DefaultRedisScript<Long> ATTEMPT_INCR_SCRIPT = new DefaultRedisScript<>(
            "local c = redis.call('incr', KEYS[1]) "
                    + "if c == 1 then redis.call('expire', KEYS[1], ARGV[1]) end "
                    + "return c", Long.class);

    private final StringRedisTemplate redisTemplate;
    private final SysUserMapper sysUserMapper;
    private final SecurityProperties securityProperties;

    /** 用户是否已启用 TOTP */
    public boolean isEnabled(SysUser user) {
        return user != null && Integer.valueOf(1).equals(user.getTotpEnabled())
                && user.getTotpSecret() != null && !user.getTotpSecret().isBlank();
    }

    /**
     * 第一步口令通过后签发一次性 preAuthToken（不签发 JWT）。
     */
    public String issuePreAuthToken(Long userId) {
        String token = UUID.randomUUID().toString().replace("-", "");
        redisTemplate.opsForValue().set(PRE_AUTH_PREFIX + token, String.valueOf(userId),
                Duration.ofSeconds(PRE_AUTH_TTL_SECONDS));
        return token;
    }

    /**
     * 第二步消费 preAuthToken（一次性），返回 userId；无效/过期返回 null。
     */
    public Long consumePreAuthToken(String preAuthToken) {
        if (preAuthToken == null || preAuthToken.isBlank()) {
            return null;
        }
        String key = PRE_AUTH_PREFIX + preAuthToken;
        String userId = redisTemplate.opsForValue().get(key);
        redisTemplate.delete(key);
        return userId == null ? null : Long.valueOf(userId);
    }

    /**
     * 绑定：生成新密钥（未启用状态），返回密钥明文与 otpauth URI 供前端出二维码。
     * <p>【2026-11-15 FIX】已启用（totp_enabled=1）的用户禁止重新绑定：否则任何人凭登录态
     * 即可覆写密钥并重置开关为未启用，把双因素"降级"成攻击者自己的验证器（COD-AUTH-02）。
     * 需换绑必须先走 disable（校验当前动态码）。
     */
    public Map<String, String> bind(Long userId, String username) {
        SysUser existing = sysUserMapper.selectById(userId);
        if (existing != null && Integer.valueOf(1).equals(existing.getTotpEnabled())) {
            log.warn("TOTP 重绑拦截: 用户已启用双因素，禁止覆写密钥, userId: {}", userId);
            throw new BusinessException("已绑定，请先停用后再重新绑定");
        }
        String secret = TotpUtil.generateSecret();
        SysUser update = new SysUser();
        update.setId(userId);
        update.setTotpSecret(encryptSecret(secret));
        update.setTotpEnabled(0);
        sysUserMapper.updateTotpSecret(update);
        log.info("TOTP 密钥已生成（未启用）, userId: {}", userId);
        return Map.of("secret", secret, "otpauthUrl", TotpUtil.otpauthUri(username, secret));
    }

    /**
     * 启用：校验用户输入的动态码正确后才生效（节流/重放拦截在 verifyPlain 内统一生效）。
     */
    public void enable(Long userId, String code) {
        SysUser user = requireBoundUser(userId);
        if (!verifyPlain(userId, decryptSecret(user.getTotpSecret()), code)) {
            throw new BusinessException("动态码错误，请确认验证器时间同步后重试");
        }
        sysUserMapper.enableTotp(userId);
        log.info("TOTP 已启用, userId: {}", userId);
    }

    /**
     * 停用：同样需要校验当前动态码，防止他人借用登录态关闭双因素（节流/重放拦截同上）。
     */
    public void disable(Long userId, String code) {
        SysUser user = requireBoundUser(userId);
        if (!verifyPlain(userId, decryptSecret(user.getTotpSecret()), code)) {
            throw new BusinessException("动态码错误");
        }
        sysUserMapper.disableTotp(userId);
        log.info("TOTP 已停用, userId: {}", userId);
    }

    /** 登录第二步：校验动态码（节流与重放拦截在 verifyPlain 内统一生效） */
    public boolean verifyCode(SysUser user, String code) {
        return isEnabled(user) && verifyPlain(user.getId(), decryptSecret(user.getTotpSecret()), code);
    }

    /**
     * 动态码明文校验（登录第二步/enable/disable/step-up 共用唯一入口）。
     * <p>【2026-11-15 FIX】三段防护（COD-AUTH-05）：
     * <ol>
     *   <li>锁定检查：{@code totp:lock:{userId}} 存在即拒绝（30 分钟窗口内失败 5 次后置位，15 分钟），
     *       报"尝试次数过多"——封住无节流 6 位码在线爆破面（10^6 空间，30s 窗口内盲试概率极低）；</li>
     *   <li>失败计数：验证失败 INCR {@code totp:attempts:{userId}}（Lua 原子 INCR+首次 EXPIRE，
     *       30 分钟窗口），达 5 次置 15 分钟锁；验证成功清零；</li>
     *   <li>重放拦截：验证成功的命中时间步 SADD 进 {@code totp:used-step:{userId}}（TTL≈90s），
     *       SADD 返回 0 说明同一 6 位码在同窗内已使用过——拒绝并计一次失败，防止截获码窗口内重放。</li>
     * </ol>
     */
    private boolean verifyPlain(Long userId, String secret, String code) {
        String lockKey = LOCK_PREFIX + userId;
        if (Boolean.TRUE.equals(redisTemplate.hasKey(lockKey))) {
            log.warn("TOTP 动态码尝试过于频繁，已锁定: userId: {}", userId);
            throw new BusinessException("动态码尝试次数过多，请15分钟后再试");
        }
        Long matchedStep = (secret == null) ? null : TotpUtil.matchedTimeStep(secret, code);
        if (matchedStep == null) {
            recordVerifyFailure(userId);
            return false;
        }
        // 重放拦截：SADD 原子判重（返回 0 = 该时间步已记录 → 同码窗口内重放）
        String usedStepKey = USED_STEP_PREFIX + userId;
        Long added = redisTemplate.opsForSet().add(usedStepKey, String.valueOf(matchedStep));
        if (added == null || added == 0) {
            log.warn("TOTP 动态码重放拦截: userId: {}, step: {}", userId, matchedStep);
            recordVerifyFailure(userId);
            throw new BusinessException("动态码已被使用，请等待下一个时间窗口后重试");
        }
        redisTemplate.expire(usedStepKey, Duration.ofSeconds(USED_STEP_TTL_SECONDS));
        // 验证成功：清零失败计数
        redisTemplate.delete(ATTEMPTS_PREFIX + userId);
        return true;
    }

    /**
     * 【2026-11-15 FIX】记录一次验证失败：Lua 原子 INCR+首次 EXPIRE（30 分钟窗口），
     * 计数达上限时置 15 分钟锁定 key（返回明确"尝试次数过多"，而非暴露剩余次数防探测细化）。
     */
    private void recordVerifyFailure(Long userId) {
        String attemptsKey = ATTEMPTS_PREFIX + userId;
        Long count = redisTemplate.execute(ATTEMPT_INCR_SCRIPT, List.of(attemptsKey),
                String.valueOf(ATTEMPT_WINDOW_SECONDS));
        if (count != null && count >= MAX_VERIFY_ATTEMPTS) {
            redisTemplate.opsForValue().set(LOCK_PREFIX + userId, String.valueOf(count),
                    Duration.ofSeconds(LOCK_SECONDS));
            log.warn("TOTP 动态码失败达上限，锁定 15 分钟: userId: {}, 失败次数: {}", userId, count);
        }
    }

    private SysUser requireBoundUser(Long userId) {
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null || user.getTotpSecret() == null || user.getTotpSecret().isBlank()) {
            throw new BusinessException("请先绑定验证器");
        }
        return user;
    }

    private String encryptSecret(String plain) {
        return Sm4Util.encryptToIvPrefixedHex(plain, securityProperties.getSm4());
    }

    private String decryptSecret(String stored) {
        return Sm4Util.decryptWithIvPrefix(stored, securityProperties.getSm4());
    }
}
