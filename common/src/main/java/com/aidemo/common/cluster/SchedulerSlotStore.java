package com.aidemo.common.cluster;

import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Duration;
import java.util.regex.Pattern;

/**
 * 定时任务槽位的强一致存储（MySQL 唯一索引）。
 *
 * <p><b>为什么不能只用 Redis：</b>Redis 主从是异步复制，主库执行 SETNX 成功后、
 * 命令还没同步到从库时主库宕机，哨兵把从库提升为新主库，这把锁就凭空消失了，
 * 另一个节点会立刻再拿到同一把锁 —— 定时任务于是被执行两次。
 * 这不是配置问题，是异步复制模型的固有限制，换 Redisson/RedLock/加 WAIT 都只是
 * 把窗口缩小，或者要求多个相互独立的主库（同一套主从不算）。</p>
 *
 * <p><b>这里换了个思路：</b>把"这个时间桶是否已被占用"这个事实写进 MySQL，
 * 由唯一索引 {@code (job_name, slot_key)} 裁决。MySQL 主库的写入是单点强一致的，
 * 两个节点同时 INSERT 同一个 job+slot，只有一个能成功，另一个拿
 * {@link DuplicateKeyException} —— 主从怎么切都不会出现两条成功记录。</p>
 *
 * <p>槽位记录会随 {@code expire_time} 自然作废；每次抢占时顺带清掉同一任务的过期记录，
 * 所以表里每个任务只保留最近几个桶，不需要额外的清理任务。</p>
 *
 * <p>可用性优先：槽位表不存在、数据库不可用等情况下自动降级为「不判重」并打印 WARN
 * （每 5 分钟最多一次），绝不让定时任务因为这张辅助表而停摆。</p>
 */
@Slf4j
public class SchedulerSlotStore {

    /** 降级后多久重试一次建表/连通性，避免每条任务刷一行 WARN */
    private static final long RETRY_INTERVAL_MILLIS = Duration.ofMinutes(5).toMillis();
    /** 毫秒→秒/分钟换算基数 */
    private static final long MILLIS_PER_SECOND = 1_000L;
    private static final long MILLIS_PER_MINUTE = 60_000L;

    private final JdbcTemplate jdbcTemplate;
    private final String table;

    /**
     * 物理表名白名单：分库部署只允许标识符形态的表名（字母/数字/下划线），
     * 由构造器校验后拼入 SQL 模板。表名不是运行时用户输入（Spring 装配传入），此处校验
     * 是 Sonar S2077 合规收口：确保拼接源不可注入。
     */
    private static final Pattern TABLE_NAME_PATTERN = Pattern.compile("^[\\w]{1,64}$");

    private volatile boolean enabled = true;
    private volatile long nextRetryAt;

    /**
     * 表名归一化 + 白名单校验：构造器与 {@link #createTableDdl(String)} 共用同一防线，
     * 确保任何拼接点（DDL 或运行时 SQL 模板）的表名都不可注入（Sonar S2077 收口）。
     */
    private static String normalizeTableName(String table) {
        String name = table;
        if (name == null || name.isBlank()) {
            name = "sys_scheduler_job_slot";
        } else {
            name = name.trim();
        }
        if (!TABLE_NAME_PATTERN.matcher(name).matches()) {
            throw new IllegalArgumentException("SchedulerSlotStore 表名只允许字母/数字/下划线（<=64字符）: " + name);
        }
        return name;
    }

    /**
     * @param table 物理表名，默认 {@code sys_scheduler_job_slot}；分库部署时各库各建一份
     */
    public SchedulerSlotStore(JdbcTemplate jdbcTemplate, String table) {
        this.jdbcTemplate = jdbcTemplate;
        this.table = normalizeTableName(table);
    }

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * 建表语句（幂等）。各服务分库部署，启动时按需自建，避免到每个库手工执行。
     */
    public static String createTableDdl(String table) {
        String name = normalizeTableName(table);
        return "CREATE TABLE IF NOT EXISTS " + name + " ("
                + " id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',"
                + " job_name VARCHAR(128) NOT NULL COMMENT '任务标识',"
                + " slot_key VARCHAR(64) NOT NULL COMMENT '时间桶，如 202610221905',"
                + " node VARCHAR(160) NOT NULL COMMENT '抢占节点 hostname:pid',"
                + " status VARCHAR(16) NOT NULL DEFAULT 'RUNNING' COMMENT 'RUNNING/DONE',"
                + " acquired_time DATETIME(3) NOT NULL COMMENT '抢占时间',"
                + " expire_time DATETIME(3) NOT NULL COMMENT '失效时间，过期后可重新抢占',"
                + " PRIMARY KEY (id),"
                + " UNIQUE KEY uk_job_slot (job_name, slot_key),"
                + " KEY idx_job_expire (job_name, expire_time)"
                + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='集群定时任务槽位（Redis 主备切换下的强一致判重）'";
    }

    /**
     * 确保槽位表存在；失败只记 WARN，交由 acquire 走降级逻辑
     *
     * @return true 表示表可用
     */
    public boolean ensureTable() {
        try {
            jdbcTemplate.execute(createTableDdl(table));
            enabled = true;
            return true;
        } catch (DataAccessException e) {
            degrade(e);
            return false;
        }
    }

    /**
     * 抢占一个时间桶。
     *
     * <p>先删除同任务同桶的过期记录（上次执行崩溃留下的），再 INSERT 靠唯一索引裁决。
     * DELETE 与 INSERT 之间即使有并发也不会出错：DELETE 只命中 {@code expire_time < NOW()} 的行，
     * 而唯一索引保证同一时刻只有一个 INSERT 能成功。</p>
     *
     * @param job  任务标识
     * @param slot 时间桶，如 {@code 202610221905}
     * @param node 当前节点
     * @param ttl  槽位有效期，应大于该桶内任务的最大执行耗时
     * @return true 表示抢到；false 表示已被其他节点占用；null 语义不存在（降级时返回 true）
     */
    public boolean acquire(String job, String slot, String node, Duration ttl) {
        if (!enabled && System.currentTimeMillis() < nextRetryAt) {
            return true;
        }

        long ttlMicros = Math.max(ttl.toMillis(), 1_000L) * MILLIS_PER_SECOND;
        try {
            // 顺带清理本任务的过期槽位：每个任务只留最近几个桶
            jdbcTemplate.update(
                    "DELETE FROM " + table + " WHERE job_name = ? AND expire_time < NOW(3)",
                    job);

            jdbcTemplate.update(
                    "INSERT INTO " + table
                            + " (job_name, slot_key, node, status, acquired_time, expire_time)"
                            + " VALUES (?, ?, ?, 'RUNNING', NOW(3), TIMESTAMPADD(MICROSECOND, ?, NOW(3)))",
                    job, slot, node, ttlMicros);

            if (!enabled) {
                log.info("[SchedulerSlotStore] 槽位表已恢复可用，重新启用数据库判重");
                enabled = true;
            }
            return true;
        } catch (DuplicateKeyException e) {
            // 唯一索引裁决：这个桶已被别的节点占住，属于正常分流
            log.debug("[SchedulerSlotStore] 槽位已被其他节点占住，跳过本次：job={}, slot={}", job, slot);
            return false;
        } catch (DataAccessException e) {
            degrade(e);
            log.warn("[SchedulerSlotStore] 槽位数据库不可用，已降级放行：job={}, slot={}", job, slot);
            return true;
        }
    }

    /**
     * 标记槽位执行完成（不删除记录，保留幂等事实直到自然过期）
     */
    public void markDone(String job, String slot) {
        if (!enabled) {
            return;
        }
        try {
            jdbcTemplate.update(
                    "UPDATE " + table + " SET status = 'DONE' WHERE job_name = ? AND slot_key = ?",
                    job, slot);
        } catch (DataAccessException e) {
            log.debug("[SchedulerSlotStore] 更新槽位状态失败（不影响调度）：job={}, slot={}, error={}",
                    job, slot, e.getMessage(), e);
        }
    }

    /**
     * 周期性清理历史槽位，供调用方按天调用；日常运行依赖 acquire 内的自清理
     */
    public int purgeExpired(Duration keep) {
        if (!enabled) {
            return 0;
        }
        long keepMicros = Math.max(keep.toMillis(), 0L) * MILLIS_PER_SECOND;
        try {
            return jdbcTemplate.update(
                    "DELETE FROM " + table + " WHERE expire_time < TIMESTAMPADD(MICROSECOND, ?, NOW(3))",
                    -keepMicros);
        } catch (DataAccessException e) {
            log.warn("[SchedulerSlotStore] 清理过期槽位失败：{}", e.getMessage(), e);
            return 0;
        }
    }

    private void degrade(DataAccessException e) {
        enabled = false;
        nextRetryAt = System.currentTimeMillis() + RETRY_INTERVAL_MILLIS;
        log.warn("[SchedulerSlotStore] 槽位表不可用，暂时降级为不判重（{} 分钟后重试）：table={}, error={}",
                RETRY_INTERVAL_MILLIS / MILLIS_PER_MINUTE, table, e.getMessage());
    }
}
