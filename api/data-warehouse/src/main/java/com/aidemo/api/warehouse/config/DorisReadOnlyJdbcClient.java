package com.aidemo.api.warehouse.config;

import com.aidemo.common.exception.BusinessException;
import com.alibaba.druid.pool.DruidDataSource;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.Statement;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 共享 Doris 只读连接池组件（收敛 AiDataQueryServiceImpl 与 DatasetServiceImpl 各自的 DruidDataSource）。
 * 支持按 {@code traceId} 登记活跃 JDBC Statement，并在收到取消信号时主动执行 {@link Statement#cancel()}。
 */
@Slf4j
@Component
public class DorisReadOnlyJdbcClient {

    private static final int DEFAULT_QUERY_TIMEOUT_SECONDS = 30;
    private static final ThreadLocal<String> TRACE_HOLDER = new ThreadLocal<>();

    private final DorisConfig dorisConfig;
    private final ConcurrentHashMap<String, Set<Statement>> activeStatements = new ConcurrentHashMap<>();
    private volatile DruidDataSource dataSource;
    private volatile JdbcTemplate jdbcTemplate;

    public DorisReadOnlyJdbcClient(DorisConfig dorisConfig) {
        this.dorisConfig = dorisConfig;
    }

    public static void setTraceId(String traceId) {
        if (traceId == null || traceId.isBlank()) {
            TRACE_HOLDER.remove();
        } else {
            TRACE_HOLDER.set(traceId.trim());
        }
    }

    public static void clearTraceId() {
        TRACE_HOLDER.remove();
    }

    /**
     * 主动取消指定 traceId 下正在执行的 Doris JDBC 查询。
     *
     * @return 触发 cancel 的 Statement 数量
     */
    public int cancelByTraceId(String traceId) {
        if (traceId == null || traceId.isBlank()) {
            return 0;
        }
        Set<Statement> statements = activeStatements.get(traceId.trim());
        if (statements == null || statements.isEmpty()) {
            return 0;
        }
        int cancelled = 0;
        for (Statement stmt : statements) {
            try {
                if (!stmt.isClosed()) {
                    stmt.cancel();
                    cancelled++;
                }
            } catch (Exception ex) {
                log.debug("取消 Doris JDBC Statement 失败: traceId={}, err={}", traceId, ex.getMessage());
            }
        }
        if (cancelled > 0) {
            log.info("已主动取消 Doris JDBC 查询: traceId={}, cancelled={}", traceId, cancelled);
        }
        return cancelled;
    }

    public JdbcTemplate getJdbcTemplate() {
        JdbcTemplate current = jdbcTemplate;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (jdbcTemplate == null) {
                try {
                    DruidDataSource ds = new DruidDataSource();
                    ds.setUrl(dorisConfig.getJdbcUrl());
                    ds.setUsername(dorisConfig.getUsername());
                    ds.setPassword(dorisConfig.getPassword());
                    ds.setDriverClassName("com.mysql.cj.jdbc.Driver");
                    ds.setMaxActive(Math.max(5, dorisConfig.getMaxPoolSize()));
                    ds.setInitialSize(1);
                    ds.setMinIdle(1);
                    ds.setValidationQuery("SELECT 1");
                    ds.setTestWhileIdle(true);
                    ds.init();
                    JdbcTemplate tpl = new JdbcTemplate(wrapDataSource(ds));
                    int timeout = dorisConfig.getQueryTimeout() > 0
                            ? dorisConfig.getQueryTimeout() : DEFAULT_QUERY_TIMEOUT_SECONDS;
                    tpl.setQueryTimeout(timeout);
                    this.dataSource = ds;
                    this.jdbcTemplate = tpl;
                    log.info("共享 Doris 只读 JDBC 连接池初始化完成, maxActive={}, queryTimeout={}s",
                            ds.getMaxActive(), timeout);
                } catch (Exception e) {
                    log.error("共享 Doris 只读 JDBC 连接池初始化失败", e);
                    throw new BusinessException("Doris 连接池初始化失败，请检查 Doris 配置或联系管理员", e);
                }
            }
            return jdbcTemplate;
        }
    }

    private DataSource wrapDataSource(DataSource delegate) {
        return (DataSource) Proxy.newProxyInstance(
                DataSource.class.getClassLoader(),
                new Class<?>[]{DataSource.class},
                (proxy, method, args) -> {
                    Object result = method.invoke(delegate, args);
                    if ("getConnection".equals(method.getName()) && result instanceof Connection conn) {
                        return wrapConnection(conn);
                    }
                    return result;
                });
    }

    private Connection wrapConnection(Connection delegate) {
        return (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                (proxy, method, args) -> {
                    Object result = method.invoke(delegate, args);
                    if (result instanceof Statement stmt) {
                        String traceId = TRACE_HOLDER.get();
                        if (traceId != null && !traceId.isBlank()) {
                            return wrapStatement(stmt, traceId);
                        }
                    }
                    return result;
                });
    }

    private Statement wrapStatement(Statement delegate, String traceId) {
        Set<Statement> bucket = activeStatements.computeIfAbsent(traceId, k -> ConcurrentHashMap.newKeySet());
        bucket.add(delegate);
        return (Statement) Proxy.newProxyInstance(
                delegate.getClass().getClassLoader(),
                delegate.getClass().getInterfaces().length > 0
                        ? delegate.getClass().getInterfaces()
                        : new Class<?>[]{Statement.class},
                (proxy, method, args) -> {
                    try {
                        return method.invoke(delegate, args);
                    } finally {
                        if ("close".equals(method.getName())) {
                            bucket.remove(delegate);
                            if (bucket.isEmpty()) {
                                activeStatements.remove(traceId, bucket);
                            }
                        }
                    }
                });
    }

    @PreDestroy
    public void destroy() {
        DruidDataSource ds = this.dataSource;
        if (ds != null) {
            ds.close();
        }
    }
}
