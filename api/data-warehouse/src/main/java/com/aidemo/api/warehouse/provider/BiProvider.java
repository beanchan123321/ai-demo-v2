//@AI-GEN:2026-11-19 [MOD] by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
package com.aidemo.api.warehouse.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.List;

/**
 * BI 数据源 Provider 抽象基类
 * <p>定义数据源操作的统一契约，各数据源类型（MySQL、API）分别实现。
 */
public abstract class BiProvider {

    private static final ObjectMapper CONFIG_MAPPER = JsonMapperFactory.create();

    /** 缺省语句超时（秒）：源库慢查询不得无限占用调用线程 */
    private static final int DEFAULT_QUERY_TIMEOUT_SECONDS = 30;
    private static final int MAX_QUERY_TIMEOUT_SECONDS = 300;

    /**
     * 测试数据源连通性
     */
    public abstract CheckResult checkStatus(String configuration);

    /**
     * 获取数据源下的表列表
     */
    public abstract List<TableInfo> getTables(String configuration);

    /**
     * 获取表的字段列表
     */
    public abstract List<FieldInfo> getTableFields(String configuration, String tableName);

    /**
     * 执行查询
     *
     * @param configuration 连接配置 JSON
     * @param sql           SQL 查询语句
     * @param limit         最大返回行数
     * @return 查询结果
     */
    public abstract QueryResult executeQuery(String configuration, String sql, int limit);

    /**
     * 执行参数绑定查询（SQL 中的 {@code ?} 与 args 按序对应）
     *
     * <p>默认实现：无参数时退化为三参版本；有参数则报错，由支持 JDBC 预编译的数据源覆盖。
     *
     * @param configuration 连接配置 JSON
     * @param sql           SQL 查询语句（含 ? 占位）
     * @param args          按序参数值（可为 null/空）
     * @param limit         最大返回行数
     * @return 查询结果
     */
    //@AI-GEN:2026-10-30 [NEW] by [GLM] CHB 等保：参数绑定查询（P0-07）
    public QueryResult executeQuery(String configuration, String sql, List<Object> args, int limit) {
        if (args == null || args.isEmpty()) {
            return executeQuery(configuration, sql, limit);
        }
        throw new com.aidemo.common.exception.BusinessException("当前数据源类型不支持 SQL 参数绑定查询");
    }

/**
     * 按序绑定参数（{@code ?} 与 args 一一对应，null 安全）
     */
    protected static void bindArgs(java.sql.PreparedStatement ps, List<Object> args) throws java.sql.SQLException {
        if (args == null || args.isEmpty()) {
            return;
        }
        for (int i = 0; i < args.size(); i++) {
            ps.setObject(i + 1, args.get(i));
        }
    }

    /**
     * 为语句设置查询超时：直连（非池化）连接没有 Druid queryTimeout 兜底，
     * 慢查询/锁等待会无限占用 Web 线程；池化路径统一再兜一层更安全。
     * //@AI-GEN:2026-11-07 [NEW] by [GLM] CHB 压测 P0：所有外部 JDBC 调用显式 query timeout
     */
    protected static void applyQueryTimeout(java.sql.PreparedStatement ps, String configuration)
            throws java.sql.SQLException {
        ps.setQueryTimeout(resolveQueryTimeoutSeconds(configuration));
    }

    /** 读取配置里的 queryTimeout（秒），缺省 30、上限 300，避免租户配置把超时放大到不可控 */
    protected static int resolveQueryTimeoutSeconds(String configuration) {
        try {
            JsonNode node = CONFIG_MAPPER.readTree(configuration);
            int timeout = node.path("queryTimeout").asInt(DEFAULT_QUERY_TIMEOUT_SECONDS);
            return Math.max(1, Math.min(timeout, MAX_QUERY_TIMEOUT_SECONDS));
        } catch (Exception e) {
            return DEFAULT_QUERY_TIMEOUT_SECONDS;
        }
    }
}
