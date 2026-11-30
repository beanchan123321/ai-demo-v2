// by [GLM] CHB（P2 配置校验：@Validated + 连接池/查询超时 @Min/@Max，绑定越界 fail-fast）
package com.aidemo.api.warehouse.config;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.validation.annotation.Validated;
/**
 * Apache Doris OLAP 引擎连接配置
 * Doris 兼容 MySQL 协议，使用 mysql-connector-j 驱动
 */
// S9438 局部抑制：@Data 生成 setter 供 Spring 属性绑定，字段构造后仍会被赋值，加 final 会破坏绑定；
// Sonar 未识别 Lombok 生成方法。
@SuppressWarnings("java:S9438")
@Data
@Validated
@Configuration
@ConfigurationProperties(prefix = "warehouse.doris")
public class DorisConfig {
    /** Doris JDBC 连接地址 */
    private String jdbcUrl = "jdbc:mysql://doris-fe:9030/datahub";
    /** Doris 数据库名 */
    private String database = "datahub";
    /** Doris 用户名 */
    private String username = "root";
    /** Doris 密码 */
    private String password = "";
    /** 最大连接池大小 */
    @Min(1)
    @Max(1024)
    private int maxPoolSize = 20;
    /** 查询超时（秒） */
    @Min(1)
    private int queryTimeout = 30;
    /**
     * JDBC URL 兜底超时参数（connect 10s / socket 120s）；URL 已带 connectTimeout 则原样返回。
     * 裸 DriverManager 连接在 Doris 不可达时会无限挂起，而调用方大多持有 CONTROL_LOCK
     * （MySQL GET_LOCK），挂死即阻塞全部启停/批量控制面。
     * // by [GLM] CHB 系统级 Doris 连接兜底超时
     */
    public String getSafeJdbcUrl() {
        String url = jdbcUrl == null ? "" : jdbcUrl;
        if (url.contains("connectTimeout=")) {
            return url;
        }
        return url + (url.contains("?") ? "&" : "?") + "connectTimeout=10000&socketTimeout=120000";
    }
}
