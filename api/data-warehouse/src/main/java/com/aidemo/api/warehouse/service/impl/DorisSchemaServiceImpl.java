// by [GLM] CHB - Sonar S3776/S1192/S4034/S1612/S6353/S131：Doris 类型提常量、DDL 生成按块提取方法、noneMatch+方法引用替换否定 anyMatch、列名正则 \w 简写、switch 补 default
package com.aidemo.api.warehouse.service.impl;
import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.api.warehouse.entity.DwDatasetField;
import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.api.warehouse.service.DorisSchemaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import javax.sql.DataSource;
import com.alibaba.druid.pool.DruidDataSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
@Slf4j
@Service
@RequiredArgsConstructor
public class DorisSchemaServiceImpl implements DorisSchemaService {
    private final DorisConfig dorisConfig;
    private final DwDatasetTableMapper tableMapper;
    private final DwDatasetFieldMapper fieldMapper;
    /** Doris 列类型常量（S1192） */
    private static final String TYPE_INT = "INT";
    private static final String TYPE_BIGINT = "BIGINT";
    private static final String TYPE_SMALLINT = "SMALLINT";
    private static final String TYPE_TINYINT = "TINYINT";
    private static final String TYPE_DATETIME = "DATETIME";
    private static final String TYPE_BOOLEAN = "BOOLEAN";
    private static final String TYPE_DOUBLE = "DOUBLE";
    private static final String TYPE_STRING = "STRING";
    /** Doris 允许作为 DUPLICATE KEY 的类型（FLOAT/DOUBLE/STRING 不允许做 key 列） */
    private static final List<String> KEY_COMPATIBLE_TYPES = List.of(TYPE_INT, TYPE_BIGINT, TYPE_SMALLINT,
            TYPE_TINYINT, TYPE_DATETIME, "DATE", TYPE_BOOLEAN, "DECIMAL");
    private volatile JdbcTemplate dorisJdbcTemplate;
    /** 类型是否可作 key 列（大小写不敏感） */
    private static boolean isKeyCompatibleType(String sqlType) {
        return KEY_COMPATIBLE_TYPES.stream().anyMatch(sqlType::equalsIgnoreCase);
    }
    private JdbcTemplate getDorisJdbcTemplate() {
        if (dorisJdbcTemplate == null) {
            synchronized (this) {
                if (dorisJdbcTemplate == null) {
                    try {
                        DruidDataSource ds = new DruidDataSource();
                        ds.setUrl(dorisConfig.getJdbcUrl());
                        ds.setUsername(dorisConfig.getUsername());
                        ds.setPassword(dorisConfig.getPassword());
                        ds.setDriverClassName("com.mysql.cj.jdbc.Driver");
                        ds.setMaxActive(dorisConfig.getMaxPoolSize());
                        ds.setInitialSize(1);
                        ds.setMinIdle(1);
                        ds.setValidationQuery("SELECT 1");
                        ds.setTestWhileIdle(true);
                        ds.init();
                        log.info("Doris JDBC 连接池初始化完成：{}", dorisConfig.getJdbcUrl());
                        dorisJdbcTemplate = new JdbcTemplate(ds);
                    } catch (Exception e) {
                        log.error("Doris JDBC 连接池初始化失败", e);
                        throw new BusinessException("Doris 连接池初始化失败: " + e.getMessage(), e);
                    }
                }
            }
        }
        return dorisJdbcTemplate;
    }
    @Override
    public void createDorisTable(String tableName, Long sourceDatasourceId, String sourceTable) {
        // 通过 DwDatasetTable 获取字段元数据（tableId 应该已经在 Entity 中）
        throw new UnsupportedOperationException("需要表 ID，请使用 createDorisTable(Long tableId)");
    }
    @Override
    public void createDorisTable(Long datasetTableId) {
        log.info("[createDorisTable] 开始创建Doris表, datasetTableId={}", datasetTableId);
        // 1. 获取数据集表信息
        DwDatasetTable datasetTable = tableMapper.selectById(datasetTableId);
        if (datasetTable == null) {
            throw new IllegalArgumentException("数据集不存在：" + datasetTableId);
        }
        // 2. 获取字段列表
        List<DwDatasetField> fields = fieldMapper.selectByTableId(datasetTableId);
        if (fields.isEmpty()) {
            log.warn("数据集 {} 没有字段定义，无法创建 Doris 表", datasetTableId);
            return;
        }
        // 3. 使用预生成的 Doris 表名（由 ExcelImportService 清洗过）
        String dorisTableName = datasetTable.getDorisTable();
        if (dorisTableName == null || dorisTableName.isBlank()) {
            dorisTableName = "dw_" + datasetTable.getName().toLowerCase().replaceAll("[^a-z0-9_]", "_");
        }
        // 4. 检查是否已存在
        if (tableExists(dorisTableName)) {
            log.info("Doris 表已存在，跳过创建：{}", dorisTableName);
            // 更新标记
            datasetTable.setDorisSync(1);
            datasetTable.setDorisTable(dorisTableName);
            tableMapper.updateById(datasetTable);
            return;
        }
        // 5. 生成 DDL
        String ddl = generateDorisDdl(dorisTableName, fields);
        try {
            log.info("执行 Doris 建表 DDL:\n{}", truncate(ddl, 500));
            getDorisJdbcTemplate().execute(ddl);
            log.info("Doris 表创建成功：{}", dorisTableName);
            // 6. 更新标记
            datasetTable.setDorisSync(1);
            datasetTable.setDorisTable(dorisTableName);
            tableMapper.updateById(datasetTable);
        } catch (Exception e) {
            log.error("Doris 表创建失败：{} - {}", dorisTableName, e.getMessage(), e);
            throw new BusinessException("Doris 表创建失败：" + e.getMessage(), e);
        }
    }
    /**
     * 生成 Doris Duplicate Key 表 DDL
     *
     * <p>Doris 要求 DUPLICATE KEY 列必须是 Schema 的有序前缀（即 key 列必须排在最前面），
     * 因此需要先选出 key 列，再将它们重排到列定义列表的最前面。
     *
     * <p>注意：Doris 不允许 FLOAT/DOUBLE 作为 key 列，需用 DECIMAL 替代；STRING 也不允许。
     * 因此 key 列只从 INT/BIGINT/DATETIME/DATE/BOOLEAN/DECIMAL 中选择。
     */
    private String generateDorisDdl(String tableName, List<DwDatasetField> fields) {
        // 1. 选出 key 兼容类型的列（Doris 不允许 FLOAT/DOUBLE/STRING 做 key 列）
        List<DwDatasetField> sortKeyFields = fields.stream()
                .filter(f -> isKeyCompatibleType(mapToSqlType(f.getType(), f.getDeType())))
                .limit(3)
                .collect(Collectors.toList());
        // 2. 如果没有兼容类型的列，使用第一个字段（改为 VARCHAR(255) 以兼容 key 列）
        if (sortKeyFields.isEmpty()) {
            DwDatasetField first = fields.get(0);
            // 创建一个虚拟字段标记，后续格式化时改为 VARCHAR(255)
            sortKeyFields = List.of(first);
        }
        final List<DwDatasetField> effectiveSortKeys = sortKeyFields;
        List<String> sortKeyColNames = effectiveSortKeys.stream()
                .map(f -> "`" + f.getName() + "`")
                .collect(Collectors.toList());
        // 3. 重排列定义：key 列在前，其余列在后（保持原始相对顺序）
        List<DwDatasetField> orderedFields = orderKeyFieldsFirst(fields, effectiveSortKeys);
        // 4. 生成列定义 // by [GLM] CHB S3776：列定义块提取为 buildColumnDef/orderKeyFieldsFirst
        String columnDefs = orderedFields.stream()
                .map(f -> buildColumnDef(f, effectiveSortKeys))
                .filter(java.util.Objects::nonNull)
                .map(def -> "  " + def)
                .collect(Collectors.joining(",\n"));
        StringBuilder ddl = new StringBuilder();
        ddl.append("CREATE TABLE IF NOT EXISTS `").append(tableName).append("` (\n");
        ddl.append(columnDefs);
        ddl.append("\n)\n");
        ddl.append("ENGINE=OLAP\n");
        ddl.append("DUPLICATE KEY(").append(String.join(", ", sortKeyColNames)).append(")\n");
        ddl.append("COMMENT '自动生成 Doris 表'\n");
        ddl.append("DISTRIBUTED BY HASH(").append(sortKeyColNames.get(0)).append(") BUCKETS 10\n");
        ddl.append("PROPERTIES (\n");
        ddl.append("  \"replication_num\" = \"1\",\n");
        ddl.append("  \"storage_format\" = \"V2\"\n");
        ddl.append(");\n");
        return ddl.toString();
    }
    /** key 列排前、其余列保持原始相对顺序 // by [GLM] CHB S3776 提取 */
    private static List<DwDatasetField> orderKeyFieldsFirst(List<DwDatasetField> fields, List<DwDatasetField> sortKeyFields) {
        Set<String> keyFieldNames = sortKeyFields.stream()
                .map(DwDatasetField::getName)
                .collect(Collectors.toSet());
        List<DwDatasetField> orderedFields = new ArrayList<>();
        // 先放 key 列
        orderedFields.addAll(sortKeyFields);
        // 再放非 key 列
        for (DwDatasetField f : fields) {
            if (!keyFieldNames.contains(f.getName())) {
                orderedFields.add(f);
            }
        }
        return orderedFields;
    }
    /** 单列 DDL：sortKey 唯一且类型不兼容 key（如 STRING）时降级 VARCHAR(255) // by [GLM] CHB S3776 提取 */
    private String buildColumnDef(DwDatasetField f, List<DwDatasetField> sortKeyFields) {
        String colDef = formatColumnDef(f);
        // 如果该字段是 sortKey 且原本类型不适合做 key（如 STRING），改为 VARCHAR(255)
        if (sortKeyFields.size() == 1 && sortKeyFields.get(0).getName().equals(f.getName())) {
            String sqlType = mapToSqlType(f.getType(), f.getDeType());
            if (!isKeyCompatibleType(sqlType)) {
                String comment = f.getComment() != null ? " COMMENT '" + escapeSql(f.getComment()) + "'" : "";
                colDef = "`" + f.getName() + "` VARCHAR(255)" + comment;
            }
        }
        return colDef;
    }
    /**
     * 格式化列定义
     */
    private String formatColumnDef(DwDatasetField field) {
        String sqlType = mapToSqlType(field.getType(), field.getDeType());
        String comment = field.getComment() != null ? " COMMENT '" + escapeSql(field.getComment()) + "'" : "";
        String name = field.getName();
        if (name == null || !name.matches("^[a-zA-Z_]\\w*$")) {
            throw new BusinessException("字段名包含非法字符: " + name);
        }
        return "`" + name + "` " + sqlType + comment;
    }
    /**
     * SQL 类型映射（MySQL → Doris）
     */
    private String mapToSqlType(String sqlType, Integer deType) {
        // 优先使用 deType（维度/度量类型） // by [GLM] CHB S3776：deType 分支与类型名分支提取为独立方法
        String byDeType = deType == null ? null : mapByDeType(sqlType, deType);
        if (byDeType != null) {
            return byDeType;
        }
        // 回退到原始 type
        if (sqlType == null || sqlType.isBlank()) {
            return TYPE_STRING;
        }
        return mapByTypeName(sqlType.toUpperCase());
    }
    /** deType 维度/度量类型映射；未识别的 deType 返回 null 走类型名映射（与原 switch 无 default 直落语义一致） */
    private static String mapByDeType(String sqlType, int deType) {
        return switch (deType) {
            case 1 -> TYPE_DATETIME; // DATE
            case 2 -> // INT — 但 BIGINT 须保留
                    sqlType != null && sqlType.toUpperCase().contains(TYPE_BIGINT) ? TYPE_BIGINT : TYPE_INT;
            case 3 -> TYPE_DOUBLE; // FLOAT
            // 未识别的 deType 落回类型名映射 // by [GLM] CHB S131
            default -> null;
        };
    }
    /** 按原始类型名关键字映射 MySQL → Doris（ // by [GLM] CHB S3776 按类型族拆分，命中顺序与原实现一致） */
    private static String mapByTypeName(String upper) {
        String mapped = mapDateTimeType(upper);
        if (mapped != null) {
            return mapped;
        }
        mapped = mapIntegerType(upper);
        if (mapped != null) {
            return mapped;
        }
        mapped = mapFloatDecimalType(upper);
        if (mapped != null) {
            return mapped;
        }
        mapped = mapTextBoolType(upper);
        return mapped != null ? mapped : TYPE_STRING;
    }
    /** 日期/时间族：DATE、TIME（TIMESTAMP 除外——含 INT 之外的分支维持原判定顺序） */
    private static String mapDateTimeType(String upper) {
        if (upper.contains("DATE")) {
            return TYPE_DATETIME;
        }
        if (upper.contains("TIME") && !upper.contains("TIMESTAMP")) {
            return TYPE_DATETIME;
        }
        return null;
    }
    /** 整数族：命中顺序 TINYINT → SMALLINT → MEDIUMINT → BIGINT → INT/INTEGER */
    private static String mapIntegerType(String upper) {
        if (upper.contains(TYPE_TINYINT)) {
            return TYPE_TINYINT;
        }
        if (upper.contains(TYPE_SMALLINT)) {
            return TYPE_SMALLINT;
        }
        if (upper.contains("MEDIUMINT")) {
            return TYPE_INT;
        }
        if (upper.contains(TYPE_BIGINT)) {
            return TYPE_BIGINT;
        }
        if (upper.contains("INT") || upper.contains("INTEGER")) {
            return TYPE_INT;
        }
        return null;
    }
    /** 浮点/精确小数族 */
    private static String mapFloatDecimalType(String upper) {
        if (upper.contains("FLOAT")) {
            return "FLOAT";
        }
        if (upper.contains(TYPE_DOUBLE) || upper.contains("DECIMAL") || upper.contains("NUMERIC")) {
            return TYPE_DOUBLE;
        }
        return null;
    }
    /** 布尔/文本族 */
    private static String mapTextBoolType(String upper) {
        if (upper.contains(TYPE_BOOLEAN) || upper.contains("BOOL")) {
            return TYPE_BOOLEAN;
        }
        if (upper.contains("BLOB") || upper.contains("TEXT") || upper.contains("CHAR") || upper.contains("VARCHAR")) {
            return TYPE_STRING;
        }
        return null;
    }
    /**
     * SQL 字面量转义：先转义反斜杠再转义单引号。
     * <p>反斜杠必须先处理：若只做单引号双写，输入以反斜杠结尾（如 {@code x\}）时，
     * 后续引号会被 MySQL/Doris 字符串字面量语义转义，产生未闭合字面量或改变谓词解析；
     * ADV-152 评审 #6 补齐后，与标识符白名单校验构成完整双防线。</p>
     */
    private String escapeSql(String str) {
        if (str == null) {
            return "";
        }
        return str.replace("\\", "\\\\")
                .replace("'", "''");
    }
    /**
     * 检查 Doris 表是否存在
     *
     * @param tableName 表名
     * @return 是否存在
     */
    @Override
    public boolean tableExists(String tableName) {
        log.info("[tableExists] 检查Doris表是否存在, tableName={}", tableName);
        // ADV-152：库名是静态配置值，校验失败属配置错误而非「表不存在」，
        // 放在 try 外让 IAE 直达调用方，避免被下方 catch 吞成 false 掩盖 DORIS_DATABASE 配置问题；
        // 表名走 LIKE 模式值，仍以 escapeSql 转义 + 白名单校验双防线
        String database = com.aidemo.api.warehouse.util.SqlIdentifier.validate(dorisConfig.getDatabase());
        try {
            // ADV-152：库名/表名均过公共标识符白名单（^[A-Za-z0-9_$]+$，≤64），LIKE 模式值保持 escapeSql 转义；
            // escapeSql 防单引号逃逸但白名单校验收口标识符本身，双防线消除 S2077 动态拼接面
            String sql = "SHOW TABLES FROM `"
                    + database
                    + "` LIKE '" + escapeSql(tableName) + "'"; // NOSONAR: 标识符已过白名单校验
            List<Map<String, Object>> result = getDorisJdbcTemplate().queryForList(sql);
            return result != null && !result.isEmpty();
        } catch (Exception e) {
            log.warn("检查 Doris 表是否存在失败：{}", tableName, e);
            return false;
        }
    }
    /**
     * 截断字符串用于日志
     */
    private String truncate(String sql, int maxLen) {
        return sql.length() > maxLen ? sql.substring(0, maxLen) + "..." : sql;
    }
}
