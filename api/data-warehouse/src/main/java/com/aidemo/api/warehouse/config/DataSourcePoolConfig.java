package com.aidemo.api.warehouse.config;

import com.aidemo.api.warehouse.provider.MysqlProvider;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;

/**
 * 数据源连接池生命周期管理
 * <p>服务停止时关闭所有动态 Druid 连接池，防止连接泄漏。
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class DataSourcePoolConfig {

    private final MysqlProvider mysqlProvider;

    @PreDestroy
    public void destroy() {
        log.info("Data Warehouse 服务停止，关闭所有动态数据源连接池...");
        mysqlProvider.closeAllPools();
        log.info("所有动态连接池已关闭");
    }
}
