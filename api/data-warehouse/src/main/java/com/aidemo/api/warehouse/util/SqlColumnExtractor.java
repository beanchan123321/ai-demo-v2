//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3776/S135：JOIN 注册与列项解析提取私有方法、合并循环 continue
package com.aidemo.api.warehouse.util;

import lombok.extern.slf4j.Slf4j;
import net.sf.jsqlparser.expression.Alias;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.AllColumns;
import net.sf.jsqlparser.statement.select.AllTableColumns;
import net.sf.jsqlparser.statement.select.FromItem;
import net.sf.jsqlparser.statement.select.Join;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.statement.select.SelectItem;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * BI 数据集 SQL 列解析器。
 * <p>静态解析 SELECT 语句（JSqlParser AST），提取全部输出列及其来源表，
 * 并标记该列是否来自 LEFT JOIN 等关联表。</p>
 *
 * <p>用途：AI 生成数据集配置时，除主表字段外，关联表（LEFT JOIN）字段同样需要
 * 生成字段解释；而 {@code dw_dataset_field} 中的字段定义可能不含关联表字段，
 * 因此需要从 SQL 中解析出完整列清单。</p>
 */
@Slf4j
@Component
public class SqlColumnExtractor {

    /**
     * 解析出的输出列。
     *
     * @param outputName   输出列名（有别名取别名，否则取原始列名）
     * @param sourceColumn 原始列名
     * @param tableAlias   来源表在 SQL 中的别名（无别名时为表名）
     * @param sourceTable  来源表真实表名
     * @param fromJoin     是否来自 JOIN 关联表（非主表）
     */
    public record SqlColumn(
            String outputName,
            String sourceColumn,
            String tableAlias,
            String sourceTable,
            boolean fromJoin
    ) {}

    /**
     * 解析出的数据源表。
     *
     * @param tableName 真实表名
     * @param alias     SQL 中的别名（无别名时为表名）
     * @param joinType  关联方式，主表为 {@code FROM}
     * @param isMain    是否为主表
     */
    public record SourceTable(String tableName, String alias, String joinType, boolean isMain) {}

    /**
     * 解析结果。
     *
     * @param columns      输出列清单（保持 SELECT 顺序）
     * @param tables       涉及的表清单（主表在前）
     * @param containsStar 是否包含 {@code *} 通配列（此时列清单不完整，无法静态展开）
     */
    public record ExtractResult(List<SqlColumn> columns, List<SourceTable> tables, boolean containsStar) {

        /** 仅返回来自 JOIN 关联表的列 */
        public List<SqlColumn> joinColumns() {
            return columns.stream().filter(SqlColumn::fromJoin).toList();
        }
    }

    /**
     * 解析 SQL 的输出列与来源表。
     * <p>解析失败或非 SELECT 语句时返回空结果，不抛异常，
     * 由调用方决定降级策略。</p>
     *
     * @param sql 数据集 SQL
     * @return 解析结果（永不为 null）
     */
    public ExtractResult extract(String sql) {
        List<SqlColumn> columns = new ArrayList<>();
        List<SourceTable> tables = new ArrayList<>();

        if (sql == null || sql.isBlank()) {
            return new ExtractResult(columns, tables, false);
        }

        try {
            Statement stmt = CCJSqlParserUtil.parse(sql);
            if (!(stmt instanceof Select select)) {
                log.warn("SQL 列解析跳过: 非 SELECT 语句");
                return new ExtractResult(columns, tables, false);
            }

            PlainSelect plainSelect = select.getPlainSelect();
            if (plainSelect == null) {
                log.warn("SQL 列解析跳过: 非简单 SELECT（可能是 UNION 等）");
                return new ExtractResult(columns, tables, false);
            }

            // 别名 → 真实表名；主表别名单独记录，用于判断列是否来自关联表
            Map<String, String> aliasToTable = new LinkedHashMap<>();
            Set<String> mainAliases = new HashSet<>();

            String mainAlias = registerTable(plainSelect.getFromItem(), aliasToTable);
            if (mainAlias != null) {
                mainAliases.add(mainAlias);
                tables.add(new SourceTable(aliasToTable.get(mainAlias), mainAlias, "FROM", true));
            }

            registerJoinTables(plainSelect, aliasToTable, tables);

            boolean containsStar = false;
            for (SelectItem<?> item : plainSelect.getSelectItems()) {
                Expression expr = item.getExpression();
                // JSqlParser 4.9 中 SelectItem 为包装类，通配列体现为 AllColumns / AllTableColumns 表达式
                if (expr instanceof AllColumns || expr instanceof AllTableColumns) {
                    containsStar = true;
                    continue;
                }
                if (expr instanceof Column column) {
                    columns.add(toSqlColumn(item, column, aliasToTable, mainAliases));
                }
                // 非列表达式（如 COUNT(*)、函数），无法静态确定来源表，跳过（ //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S135 合并 continue）
            }

            log.info("SQL 列解析完成: 输出列={}, 涉及表={}, 关联表列={}, 含通配={}",
                    columns.size(), tables.size(), columns.stream().filter(SqlColumn::fromJoin).count(), containsStar);
            return new ExtractResult(columns, tables, containsStar);

        } catch (Exception e) {
            log.warn("SQL 列解析失败: {}", e.getMessage());
            return new ExtractResult(columns, tables, false);
        }
    }

    /** 注册全部 JOIN 的别名 → 表名映射与来源表清单（ //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 整块提取） */
    private void registerJoinTables(PlainSelect plainSelect, Map<String, String> aliasToTable, List<SourceTable> tables) {
        List<Join> joins = plainSelect.getJoins();
        if (joins == null) {
            return;
        }
        for (Join join : joins) {
            String alias = registerTable(join.getRightItem(), aliasToTable);
            if (alias == null) {
                continue;
            }
            tables.add(new SourceTable(aliasToTable.get(alias), alias, describeJoin(join), false));
        }
    }

    /** 单个 SELECT 列项 → 输出列元数据（输出名/来源列/来源表/是否关联表列） */
    private SqlColumn toSqlColumn(SelectItem<?> item, Column column,
                                  Map<String, String> aliasToTable, Set<String> mainAliases) {
        String sourceColumn = column.getColumnName();
        Alias alias = item.getAlias();
        String outputName = alias != null ? stripQuotes(alias.getName()) : stripQuotes(sourceColumn);

        String tableRef = column.getTable() != null ? stripQuotes(column.getTable().getName()) : null;
        String sourceTable = tableRef != null ? aliasToTable.getOrDefault(tableRef, tableRef) : null;
        boolean fromJoin = tableRef != null && !mainAliases.contains(tableRef);

        return new SqlColumn(outputName, sourceColumn, tableRef, sourceTable, fromJoin);
    }

    /**
     * 登记 FROM / JOIN 中的表，返回其在 SQL 中的引用名（别名优先）。
     * 子查询等非物理表返回 null。
     */
    private String registerTable(FromItem fromItem, Map<String, String> aliasToTable) {
        if (!(fromItem instanceof Table table)) {
            return null;
        }
        String realName = stripQuotes(table.getName());
        String alias = table.getAlias() != null ? stripQuotes(table.getAlias().getName()) : realName;
        aliasToTable.put(alias, realName);
        aliasToTable.putIfAbsent(realName, realName);
        return alias;
    }

    /**
     * 描述 JOIN 类型（判断顺序敏感：LEFT OUTER JOIN 同时满足 isLeft 与 isOuter）。
     */
    private String describeJoin(Join join) {
        if (join.isLeft()) {
            return "LEFT JOIN";
        }
        if (join.isRight()) {
            return "RIGHT JOIN";
        }
        if (join.isFull()) {
            return "FULL JOIN";
        }
        if (join.isCross() || join.isSimple()) {
            return "CROSS JOIN";
        }
        if (join.isInner()) {
            return "INNER JOIN";
        }
        return "JOIN";
    }

    /**
     * 去除标识符两侧的反引号、双引号等。
     */
    private String stripQuotes(String name) {
        if (name == null) {
            return null;
        }
        return name.replace("`", "").replace("\"", "").trim();
    }
}
