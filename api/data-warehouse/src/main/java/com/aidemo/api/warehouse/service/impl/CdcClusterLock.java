//@AI-GEN:2026-10-16 [NEW] by [GLM] CHB
package com.aidemo.api.warehouse.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * MySQL advisory lock shared by every data-warehouse instance connected to the same database.
 * The JDBC connection stays borrowed for the entire protected action, so the lock has no
 * lease timeout that could expire while a long SeaTunnel request is still in flight.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CdcClusterLock {

    public static final String CONTROL_LOCK = "ai_demo_seatunnel_cdc_control";
    public static final String POLL_LOCK = "ai_demo_seatunnel_status_poll";
    public static final String BATCH_TRIGGER_LOCK = "ai_demo_batch_cron_trigger";
    /** 物化表定时刷新互斥：多 pod 部署下防止多实例并发 TRUNCATE/INSERT 同一物化表。 */
    public static final String REFRESH_LOCK = "ai_demo_materialized_refresh";
    /** CDC 批量重启批次提交互斥（短锁：批次判断+落库+启动执行线程）。 */
    public static final String RESTART_BATCH_SUBMIT_LOCK = "ai_demo_cdc_restart_submit";

    private final JdbcTemplate jdbcTemplate;

    /**
     * Runs an action only if this instance acquires the named lock immediately.
     * MySQL GET_LOCK is server-wide for clients connected to the same MySQL instance.
     */
    public boolean tryRun(String lockName, Runnable action) {
        if (lockName == null || lockName.isBlank() || lockName.length() > 64) {
            throw new IllegalArgumentException("MySQL advisory lock name must contain 1-64 characters");
        }
        return Boolean.TRUE.equals(jdbcTemplate.execute((ConnectionCallback<Boolean>) connection -> {
            if (!acquire(connection, lockName)) {
                return false;
            }
            try {
                action.run();
                return true;
            } finally {
                release(connection, lockName);
            }
        }));
    }

    private boolean acquire(java.sql.Connection connection, String lockName) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT GET_LOCK(?, 0)")) {
            statement.setString(1, lockName);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() && resultSet.getInt(1) == 1;
            }
        }
    }

    private void release(java.sql.Connection connection, String lockName) {
        try (PreparedStatement statement = connection.prepareStatement("SELECT RELEASE_LOCK(?)")) {
            statement.setString(1, lockName);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next() || resultSet.getInt(1) != 1) {
                    log.warn("MySQL advisory lock release was not confirmed: lockName={}", lockName);
                }
            }
        } catch (SQLException e) {
            // Closing the JDBC connection also releases any remaining session-scoped lock.
            log.warn("Failed to release MySQL advisory lock; closing connection will release it: lockName={}, error={}",
                    lockName, e.getMessage());
        }
    }
}
