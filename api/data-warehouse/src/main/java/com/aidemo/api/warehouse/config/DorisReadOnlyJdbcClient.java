package com.aidemo.api.warehouse.config;

import com.aidemo.common.exception.BusinessException;
import com.alibaba.druid.pool.DruidDataSource;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 共享 Doris 只读连接池组件（收敛 AiDataQueryServiceImpl 与 DatasetServiceImpl 各自的 DruidDataSource）。
 */
@Slf4j
@Component
public class DorisReadOnlyJdbcClient {

    private static final int DEFAULT_QUERY_TIMEOUT_SECONDS = 30;

    private final DorisConfig dorisConfig;
    private volatile DruidDataSource dataSource;
    private volatile JdbcTemplate jdbcTemplate;

    public DorisReadOnlyJdbcClient(DorisConfig dorisConfig) {
        this.dorisConfig = dorisConfig;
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
                    JdbcTemplate tpl = new JdbcTemplate(ds);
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

    @PreDestroy
    public void destroy() {
        DruidDataSource ds = this.dataSource;
        if (ds != null) {
            ds.close();
        }
    }
}
