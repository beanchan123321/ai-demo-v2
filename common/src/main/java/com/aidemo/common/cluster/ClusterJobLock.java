package com.aidemo.common.cluster;

import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * 集群定时任务互斥。
 *
 * <p>所有 {@code @Scheduled} 任务在多副本/多机部署下都会被每个节点各触发一次：
 * 重复采集、重复告警、重复物化、重复发通知。</p>
 *
 * <h2>为什么正确性不能只靠 Redis</h2>
 * <p>Redis 主从异步复制：主库 SETNX 成功 → 尚未同步到从库 → 主库宕机 → 哨兵提升从库 →
 * 锁消失 → 另一节点立刻拿到同一把锁 → 任务执行两次。这是复制模型的固有限制，
 * 不是参数没调好；Redisson、RedLock、{@code WAIT} 都无法在「同一套主从」内根治
 * （RedLock 要求多个相互独立的 master）。</p>
 *
 * <h2>本实现的分层</h2>
 * <ul>
 *   <li><b>MySQL 唯一索引 = 权威判定</b>（{@link SchedulerSlotStore}）：
 *       同一 {@code job + 时间桶} 只有一条 INSERT 能成功，主从怎么切都不会有两条；</li>
 *   <li><b>Redis = 前置快速失败</b>：先 SETNX，命中已存在就直接跳过，省掉一次数据库往返。
 *       Redis 说成功<b>不等于</b>抢到，必须再过数据库；Redis 丢了锁也只是多打一次数据库。</li>
 * </ul>
 *
 * <p>于是无论 Redis 是单节点、主从还是哨兵集群，切换瞬间最多造成「多一次数据库写入尝试」，
 * 不会造成重复执行。</p>
 *
 * <p><b>不要求部署 Redis 主从/哨兵。</b>本类只把 Redis 当成「可随时失联的加速层」：
 * 单节点 Redis 重启、被 {@code allkeys-lru} 淘汰锁、网络抖动、切主导致连接报
 * {@code READONLY}，全部走同一条降级路径 —— 记一次 WARN，转数据库裁决。
 * 因此不需要改 Redis 部署形态，代码本身就能兼容。</p>
 *
 * <h2>为什么 Redis 调用必须带超时</h2>
 * <p>Lettuce 默认命令超时是 60 秒。Redis 一挂，一次 {@code SETNX} 就能把
 * {@code @Scheduled} 线程（Spring 默认还是单线程）卡住整整一分钟，所有定时任务跟着排队。
 * 这里所有 Redis 调用都丢到固定大小的池子里、{@value #REDIS_CALL_TIMEOUT_MILLIS}ms 拿不到结果
 * 就放弃加速改走数据库；池子被占满说明 Redis 长时间不可用，直接拒绝新调用（同样降级）。</p>
 *
 * <p>降级策略：Redis 不可用 → 直接走数据库；数据库也不可用 → 放行并记 WARN
 * （宁可重复执行，也不能让定时任务停摆）。</p>
 *
 * <p>由 {@link ClusterJobLockConfig} 条件装配，不要直接加 {@code @Component}：
 * 没有 Redis/DataSource 的服务不应该被这个类拖垮启动。</p>
 */
@Slf4j
public class ClusterJobLock {

    private static final String LEADER_PREFIX = "cluster:job:leader:";
    private static final String SLOT_PREFIX = "cluster:job:slot:";
    private static final String RUN_PREFIX = "cluster:job:running:";

    /** 租约最小 2 分钟、最大 30 分钟：超过上限时每个周期重新选举，仍保证单节点执行 */
    private static final Duration MIN_LEASE = Duration.ofMinutes(2);
    private static final Duration MAX_LEASE = Duration.ofMinutes(30);

    /**
     * Redis 调用的硬超时。定时任务的频率最低也是秒级，超过这个时间还没返回的命令
     * 已经失去意义（本分钟该由谁执行已经能由数据库决定），必须立刻降级。
     */
    private static final long REDIS_CALL_TIMEOUT_MILLIS = 500L;

    /**
     * Redis 调用专用线程池：固定 2 线程，避免 Redis 卡住时无限堆线程；
     * 队列满即拒绝，由调用方按「Redis 不可用」降级。
     */
    private static final ExecutorService REDIS_CALL_POOL = new ThreadPoolExecutor(
            2, 2, 60L, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(16),
            (r) -> {
                Thread t = new Thread(r, "cluster-lock-redis");
                t.setDaemon(true);
                return t;
            },
            new ThreadPoolExecutor.AbortPolicy());

    /** 持有者续租：只有 token 匹配才延长，避免抢占他人租约 */
    private static final DefaultRedisScript<Long> RENEW_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('pexpire', KEYS[1], ARGV[2]) else return 0 end",
            Long.class);

    /** 释放：只有 token 匹配才删除，避免误删其他节点刚获取的锁 */
    private static final DefaultRedisScript<Long> RELEASE_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    /** 可为 null：未配置 Redis 时直接走数据库判定 */
    private final StringRedisTemplate redisTemplate;

    /** 可为 null：无 DataSource 的服务退化为 Redis-only（弱一致） */
    private final SchedulerSlotStore slotStore;

    private volatile String nodeName;

    public ClusterJobLock(StringRedisTemplate redisTemplate, SchedulerSlotStore slotStore) {
        this.redisTemplate = redisTemplate;
        this.slotStore = slotStore;
        if (redisTemplate == null && slotStore == null) {
            log.warn("[ClusterJobLock] 既无 Redis 也无数据库，集群定时任务互斥已禁用（多节点部署会重复执行）");
        } else if (slotStore == null) {
            log.warn("[ClusterJobLock] 未配置 DataSource，仅用 Redis 判重：Redis 主备切换瞬间可能重复执行");
        } else {
            log.debug("[ClusterJobLock] Redis 与数据库槽位均可用，完整双通道互斥生效");
        }
    }

    /**
     * 集群内每个时间桶只执行一次（推荐入口）。
     *
     * @param job    任务标识，建议按服务加前缀，如 {@code device:inspection-scan}
     * @param slot   时间桶，需能唯一标识「这一次」，如 {@code yyyyMMddHHmm}
     * @param ttl    槽位有效期，应大于该桶内最大执行耗时
     * @param action 任务体
     * @return true 表示本节点执行了
     */
    public boolean runOnce(String job, String slot, Duration ttl, Runnable action) {
        if (!tryAcquireSlot(job, slot, ttl)) {
            log.info("[ClusterJobLock] 该时间桶已由其他节点执行，跳过：job={}, slot={}, node={}",
                    job, slot, node());
            return false;
        }
        // 运行锁只防同节点/跨节点的并发重入，正确性仍由上面的槽位保证
        String token = tryLockRunning(job, ttl);
        if (token == null) {
            log.info("[ClusterJobLock] 任务正在执行中，跳过本次：job={}, node={}", job, node());
            return false;
        }
        try {
            action.run();
            if (slotStore != null) {
                slotStore.markDone(job, slot);
            }
            return true;
        } finally {
            unlockRunning(job, token);
        }
    }

    /**
     * 按周期执行，由领导租约控制（{@link #runOnce} 之外的补充入口）。
     *
     * <p>注意：领导租约只存在于 Redis，是<b>弱一致</b>的 —— 主备切换后需要一个租约周期
     * 才能收敛，期间可能重复执行。要求严格幂等的任务请用 {@link #runOnce}。</p>
     */
    public boolean runIfLeader(String job, long periodMillis, Runnable action) {
        Duration lease = leaseFor(periodMillis);
        if (!tryBecomeLeader(job, lease)) {
            log.debug("[ClusterJobLock] 其他节点持有任务领导权，跳过：job={}, node={}", job, node());
            return false;
        }
        String token = tryLockRunning(job, lease);
        if (token == null) {
            log.info("[ClusterJobLock] 任务正在执行中，跳过本次：job={}, node={}", job, node());
            return false;
        }
        try {
            action.run();
            return true;
        } finally {
            unlockRunning(job, token);
        }
    }

    /**
     * 抢占时间桶：Redis 前置过滤 + 数据库唯一索引裁决。
     *
     * @return true 表示本节点可以执行
     */
    public boolean tryAcquireSlot(String job, String slot, Duration ttl) {
        // 1. Redis 快路径：明确已被占用就直接退出，省一次数据库往返。
        //    这里「成功」只代表可以继续去数据库抢，不代表已经抢到。
        if (redisTemplate != null) {
            String key = SLOT_PREFIX + job + ":" + slot;
            try {
                Boolean acquired = redisCall("槽位预检",
                        () -> redisTemplate.opsForValue().setIfAbsent(key, node(), ttl));
                if (!Boolean.TRUE.equals(acquired)) {
                    return false;
                }
            } catch (Exception e) {
                // Redis 挂了/正在切主/命令超时：直接放弃这道预检，交给数据库判定
                log.warn("[ClusterJobLock] Redis 预检失败，转数据库判定：job={}, slot={}, error={}",
                        job, slot, e.getMessage());
            }
        }

        // 2. 数据库唯一索引：真正的裁决点，不受 Redis 主备切换影响
        if (slotStore != null && slotStore.isEnabled()) {
            return slotStore.acquire(job, slot, node(), ttl);
        }

        // 3. 无数据库可用：退化为「Redis 说了算」，并保持原有放行语义
        return true;
    }

    /**
     * 按调度周期自动分桶的抢占（{@code @Scheduled(fixedRate/fixedDelay/cron)} 通用）。
     *
     * <p>桶号 = {@code epochMilli / periodMillis}，同一周期内所有节点算出同一个桶，
     * 因此不需要各任务自己拼时间格式，也不受时区影响。</p>
     *
     * @param job          任务标识
     * @param periodMillis 调度周期（毫秒），必须与 {@code @Scheduled} 保持一致
     * @param ttl          槽位有效期，建议 ≥ 周期且大于单次执行耗时
     */
    public boolean tryAcquirePeriodSlot(String job, long periodMillis, Duration ttl) {
        long period = Math.max(periodMillis, 1_000L);
        String slot = String.valueOf(System.currentTimeMillis() / period);
        return tryAcquireSlot(job, slot, ttl);
    }

    /**
     * 尝试成为任务领导节点（已持有则续租）
     *
     * @return true 表示当前节点持有领导权，可以执行
     */
    public boolean tryBecomeLeader(String job, Duration lease) {
        String key = LEADER_PREFIX + job;
        String me = node();
        try {
            Boolean acquired = redisCall("领导租约",
                    () -> redisTemplate.opsForValue().setIfAbsent(key, me, lease));
            if (Boolean.TRUE.equals(acquired)) {
                return true;
            }
            Long renewed = redisCall("领导续租",
                    () -> redisTemplate.execute(RENEW_SCRIPT, List.of(key), me, String.valueOf(lease.toMillis())));
            return renewed != null && renewed > 0;
        } catch (Exception e) {
            log.warn("[ClusterJobLock] 领导租约读写失败，降级放行：job={}, error={}", job, e.getMessage());
            return true;
        }
    }

    /**
     * 获取任务运行锁（不阻塞）
     *
     * @return 持有凭证；null 表示已被其他执行体占用
     */
    public String tryLockRunning(String job, Duration lease) {
        String key = RUN_PREFIX + job;
        String token = node() + ":" + UUID.randomUUID();
        try {
            Boolean acquired = redisCall("运行锁获取",
                    () -> redisTemplate.opsForValue().setIfAbsent(key, token, lease));
            if (Boolean.TRUE.equals(acquired)) {
                return token;
            }
            return null;
        } catch (Exception e) {
            log.warn("[ClusterJobLock] 运行锁获取失败，降级放行：job={}, error={}", job, e.getMessage());
            return token;
        }
    }

    /**
     * 释放任务运行锁（仅当 token 匹配）
     */
    public void unlockRunning(String job, String token) {
        if (token == null || redisTemplate == null) {
            return;
        }
        try {
            redisCall("运行锁释放",
                    () -> redisTemplate.execute(RELEASE_SCRIPT, List.of(RUN_PREFIX + job), token));
        } catch (Exception e) {
            // 锁会随租约自动过期，这里只记录
            log.warn("[ClusterJobLock] 运行锁释放失败，等待租约过期：job={}, error={}", job, e.getMessage());
        }
    }

    /**
     * 带硬超时的 Redis 调用。
     *
     * <p>调度线程绝不能被 Redis 拖住：Lettuce 默认命令超时 60 秒，Redis 故障时
     * 一次 SETNX 就能阻塞整个 {@code @Scheduled} 线程池。这里统一 500ms 截断，
     * 超时/拒绝/命令异常都抛出去，由调用方按「Redis 不可用」降级到数据库。</p>
     *
     * <p>超时后底层命令可能仍在执行（虚拟机线程无法强行中断 Lettuce 的 IO），
     * 但这只会多占一个池内线程，不影响正确性 —— 权威判定始终在数据库。</p>
     */
    private <T> T redisCall(String scene, Supplier<T> op) {
        Future<T> future;
        try {
            future = REDIS_CALL_POOL.submit(op::get);
        } catch (RejectedExecutionException e) {
            throw new IllegalStateException("Redis 调用队列已满，跳过 " + scene);
        }
        try {
            return future.get(REDIS_CALL_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            log.warn("[ClusterJobLock] Redis 调用超时，已取消并降级：scene={}, timeout={}ms",
                    scene, REDIS_CALL_TIMEOUT_MILLIS);
            throw new IllegalStateException(scene + " 超时 " + REDIS_CALL_TIMEOUT_MILLIS + "ms");
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            log.warn("[ClusterJobLock] Redis 调用被中断，已恢复中断标记并降级：scene={}", scene);
            throw new IllegalStateException(scene + " 被中断");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException re) {
                log.warn("[ClusterJobLock] Redis 调用失败，降级：scene={}, error={}", scene, re.getMessage());
                throw re;
            }
            log.warn("[ClusterJobLock] Redis 调用失败，降级：scene={}, error={}", scene, cause);
            throw new IllegalStateException(scene + " 失败：" + cause, cause);
        }
    }

    /**
     * 当前节点标识（hostname:pid），用于区分日志来源与租约持有者
     */
    public String node() {
        String name = nodeName;
        if (name != null) {
            return name;
        }
        nodeName = resolveHostName() + ":" + ProcessHandle.current().pid();
        return nodeName;
    }

    /**
     * 租约时长：周期 2 倍，夹在 [2 分钟, 30 分钟]，保证远大于单次执行耗时
     */
    public static Duration leaseFor(long periodMillis) {
        Duration lease = Duration.ofMillis(Math.max(periodMillis, 1_000L) * 2);
        if (lease.compareTo(MIN_LEASE) < 0) {
            return MIN_LEASE;
        }
        if (lease.compareTo(MAX_LEASE) > 0) {
            return MAX_LEASE;
        }
        return lease;
    }

    private static String resolveHostName() {
        try {
            return java.net.InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            log.warn("[ClusterJobLock] 获取主机名失败，降级为 unknown-host", e);
            return "unknown-host";
        }
    }
}
