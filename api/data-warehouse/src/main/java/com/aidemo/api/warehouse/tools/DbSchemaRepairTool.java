// by [GLM] ZR 数据模型不一致修复工具
// by [GLM] CHB - Sonar S106：System.out 改 SLF4J logger（CLI 输出语义不变）
package com.aidemo.api.warehouse.tools;
import lombok.extern.slf4j.Slf4j;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
/**
 * 结构与代码不一致时的修复工具（使用应用自身的连接参数，避免运维另行提供 DBA 账号）。
 *
 * <p>典型场景：`dw_dataset_table.create_by` 在建表脚本中定义为 {@code VARCHAR(50)}（存用户名），
 * 但某些环境实际为 {@code BIGINT}，导致保存数据集时报
 * {@code Incorrect integer value: 'admin' for column 'create_by'}。
 *
 * <p>用法（在容器内执行）：
 * <pre>
 * java -cp app.jar -Dloader.main=com.aidemo.api.warehouse.tools.DbSchemaRepairTool \
 *      org.springframework.boot.loader.launch.PropertiesLauncher \
 *      --sql "ALTER TABLE dw_dataset_table MODIFY COLUMN create_by VARCHAR(50)"
 * </pre>
 * 不带 {@code --sql} 时只打印当前列类型，不做任何修改。
 */
@Slf4j
public final class DbSchemaRepairTool {
    private DbSchemaRepairTool() {
    }
    public static void main(String[] args) {
        String sql = null;
        for (int i = 0; i < args.length; i++) {
            if ("--sql".equals(args[i]) && i + 1 < args.length) {
                sql = args[i + 1];
            }
        }
        String url = System.getenv("SPRING_DATASOURCE_URL");
        String user = System.getenv("SPRING_DATASOURCE_USERNAME");
        String pwd = System.getenv("SPRING_DATASOURCE_PASSWORD");
        if (url == null || user == null) {
            throw new IllegalStateException("缺少 SPRING_DATASOURCE_URL / USERNAME 环境变量");
        }
        try (Connection conn = DriverManager.getConnection(url, user, pwd);
             Statement st = conn.createStatement()) {
            try (ResultSet rs = st.executeQuery(
                    "SELECT COLUMN_TYPE FROM information_schema.COLUMNS "
                            + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'dw_dataset_table' "
                            + "AND COLUMN_NAME = 'create_by'")) {
                if (rs.next()) {
                    log.info("[当前] dw_dataset_table.create_by 类型 = {}", rs.getString(1));
                } else {
                    log.info("[当前] 未找到 create_by 列，请确认库表是否正确");
                    return;
                }
            }
            if (sql == null || sql.isBlank()) {
                log.info("[提示] 未提供 --sql，仅检查不修改");
                return;
            }
            st.execute(sql);
            log.info("[完成] 已执行: {}", sql);
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException("数据库连接或 SQL 执行失败", e);
        }
    }
}
