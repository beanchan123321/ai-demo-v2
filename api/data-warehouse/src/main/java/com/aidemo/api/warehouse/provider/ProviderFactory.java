package com.aidemo.api.warehouse.provider;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Provider 工厂 - 根据数据源类型获取对应的 Provider 实现
 */
@Component
@RequiredArgsConstructor
public class ProviderFactory {

    private final MysqlProvider mysqlProvider;
    private final PostgreSQLProvider postgresqlProvider;
    private final ApiProvider apiProvider;
    private final DorisProvider dorisProvider;

    /**
     * 根据数据源类型获取 Provider
     *
     * @param type 数据源类型（mysql / postgresql / opengauss / api / doris）
     * @return 对应的 Provider 实现
     */
    public BiProvider getProvider(String type) {
        return switch (type.toLowerCase()) {
            case "mysql" -> mysqlProvider;
            case "postgresql", "opengauss" -> postgresqlProvider;
            case "api" -> apiProvider;
            case "doris" -> dorisProvider;
            default -> throw new IllegalArgumentException("不支持的数据源类型：" + type);
        };
    }

    /**
     * 获取 MySQL Provider（用于连接池操作）
     */
    public MysqlProvider getMysqlProvider() {
        return mysqlProvider;
    }

    /**
     * 获取 PostgreSQL Provider（用于连接池操作）
     */
    public PostgreSQLProvider getPostgreSQLProvider() {
        return postgresqlProvider;
    }

    /**
     * 获取 API Provider（用于 API 数据拉取）
     */
    public ApiProvider getApiProvider() {
        return apiProvider;
    }

    /**
     * 获取 Doris Provider（用于 OLAP 查询）
     */
    public DorisProvider getDorisProvider() {
        return dorisProvider;
    }
}
