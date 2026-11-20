//@AI-GEN:2026-11-17 [FIX] by [GLM] CHB - 双构造器无 @Autowired 标注致 Spring 回退无参构造器失败（No default constructor found，上下文起不来）：给生产构造器补 @Autowired
//@AI-GEN:2026-11-15 [NEW] by [GLM] CHB - 审计哈希链跨进程写锁（fail-closed，COD-FILE-03 并发写互斥）：替代 ClusterJobLock.tryLockRunning 的 fail-open 语义
// （tryLockRunning 在 Redis 异常时降级放行并返回伪 token，与哈希链"宁可延迟也不能写坏链"矛盾——
//  Redis 不可用期间两个副本同时进 doSaveBatch，空表时 SELECT...FOR UPDATE 锁不到行会各自以 GENESIS 建链导致分叉）。
//  本锁 Redis 异常一律抛出让调用方中止本轮写入（MQ 重试），另以足够覆盖最坏批次时长的 TTL 兜底租约过期。
package com.aidemo.api.log.support;

import com.aidemo.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * 审计哈希链跨进程写锁（SETNX 命名锁，first-insert 互斥）。
 *
 * <p>语义约定（等保 2.0 哈希链防篡改，与 Javadoc"宁可延迟也不能写坏链"对齐）：</p>
 * <ul>
 *   <li><b>fail-closed</b>：Redis 命令异常时抛 {@link BusinessException} 中止本轮写入，
 *       绝不降级放行——锁状态未知时写入可能并发分叉；调用方（MQ 消费者）按失败重试；</li>
 *   <li><b>竞争重试</b>：锁被占用（返回 false）时有界阻塞重试，耗尽后返回 null，调用方抛"写入繁忙"；</li>
 *   <li><b>租约</b>：TTL 覆盖最坏批次时长（见 {@link #LEASE_TTL}），不做事务内续期
 *       （事务内禁止网络调用），持有者崩溃后靠租约自然过期自愈；</li>
 *   <li><b>释放</b>：compare-and-delete Lua 脚本，仅持有者本人可释放，由调用方放 finally 保证执行。</li>
 * </ul>
 */
@Slf4j
@Component
public class AuditChainLock {

    /** 命名锁 key（Redis SETNX，跨进程互斥保 first-insert：空表首条记录只有一个副本能建链） */
    public static final String LOCK_KEY = "admin-log:audit:chain:write";

    /**
     * 锁租约 TTL：覆盖最坏批次时长。批次上限 = CONSUME_BATCH_SIZE(50) 条审计记录，
     * 按单条 insert 极端 2s 估算最坏 100s，取 120s 并留余量；正常批次毫秒级完成即释放。
     * 不做事务内续期（事务内禁止网络调用）；持有者进程崩溃时最多阻塞后续写入 120s（MQ 重试消化）。
     */
    static final Duration LEASE_TTL = Duration.ofSeconds(120);

    /** 竞争重试次数 × 间隔 ≈ 有界阻塞上限（50 × 200ms ≈ 10s），耗尽返回 null 让 MQ 稍后重试 */
    private final int maxRetries;
    private final long retryIntervalMillis;
    private final StringRedisTemplate redisTemplate;

    /** 释放：只有 token 匹配才删除，避免误删其他副本刚获取的锁 */
    private static final DefaultRedisScript<Long> RELEASE_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    /** 生产构造器：多构造器场景必须显式标注，否则 Spring 回退找无参构造器导致启动失败 */
    @Autowired
    public AuditChainLock(StringRedisTemplate redisTemplate) {
        this(redisTemplate, 50, 200L);
    }

    /** 测试用：可注入重试参数，避免用例等待真实 10s 阻塞 */
    AuditChainLock(StringRedisTemplate redisTemplate, int maxRetries, long retryIntervalMillis) {
        this.redisTemplate = redisTemplate;
        this.maxRetries = maxRetries;
        this.retryIntervalMillis = retryIntervalMillis;
    }

    /**
     * 获取哈希链写锁。
     *
     * @return 锁 token；竞争重试耗尽返回 null（调用方按"写入繁忙"处理）
     * @throws BusinessException Redis 异常时抛出（fail-closed，绝不带未知锁状态进入写链事务）
     */
    public String acquire() {
        for (int i = 0; i < maxRetries; i++) {
            String token = UUID.randomUUID().toString();
            Boolean acquired;
            try {
                acquired = redisTemplate.opsForValue().setIfAbsent(LOCK_KEY, token, LEASE_TTL);
            } catch (Exception e) {
                // fail-closed：锁状态未知（连接失败/超时/只读切换），宁可延迟也不能写坏链
                log.warn("[AuditChainLock] Redis 写锁获取失败，本轮审计链写入中止（fail-closed）: error={}", e.getMessage());
                throw new BusinessException("审计链写锁暂不可用（Redis 异常），请稍后重试", e);
            }
            if (Boolean.TRUE.equals(acquired)) {
                log.debug("[AuditChainLock] 写锁获取成功: token={}, lease={}s", token, LEASE_TTL.toSeconds());
                return token;
            }
            // 锁被其他副本/线程持有：有界等待
            try {
                Thread.sleep(retryIntervalMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        return null;
    }

    /** 释放写锁（仅 token 匹配时删除）；释放失败只记日志，锁随租约自然过期，不影响链正确性 */
    public void release(String token) {
        if (token == null) {
            return;
        }
        try {
            redisTemplate.execute(RELEASE_SCRIPT, List.of(LOCK_KEY), token);
        } catch (Exception e) {
            log.warn("[AuditChainLock] 写锁释放失败，等待租约({}s)过期: error={}", LEASE_TTL.toSeconds(), e.getMessage());
        }
    }
}
