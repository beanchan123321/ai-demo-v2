// by [GLM] CHB - Sonar S5998：checkCalcColumn 的列名正则拆为逐段校验（消除嵌套重复在超长输入下的递归栈溢出风险），校验语义不变
// by [GLM] CHB - Sonar 残项 S5843：危险语法正则再拆为四条独立 Pattern 顺序匹配（替代单条复杂备选正则，命中即拒绝语义不变）；前序 S5843/S3776/S135/S127 同批
package com.aidemo.api.warehouse.util;
import com.aidemo.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.expression.BinaryExpression;
import net.sf.jsqlparser.expression.CaseExpression;
import net.sf.jsqlparser.expression.DateValue;
import net.sf.jsqlparser.expression.DoubleValue;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.Function;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.NotExpression;
import net.sf.jsqlparser.expression.NullValue;
import net.sf.jsqlparser.expression.Parenthesis;
import net.sf.jsqlparser.expression.SignedExpression;
import net.sf.jsqlparser.expression.StringValue;
import net.sf.jsqlparser.expression.TimeKeyExpression;
import net.sf.jsqlparser.expression.TimestampValue;
import net.sf.jsqlparser.expression.WhenClause;
import net.sf.jsqlparser.expression.operators.relational.Between;
import net.sf.jsqlparser.expression.operators.relational.ExpressionList;
import net.sf.jsqlparser.expression.operators.relational.InExpression;
import net.sf.jsqlparser.expression.operators.relational.IsNullExpression;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.util.TablesNamesFinder;
import org.springframework.stereotype.Component;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
/**
 * BI SQL 安全校验器。
 *
 * <p>【等保2.0 B3-1】由「正则黑名单」改为「AST 结构 + 系统对象拒绝 + 危险函数拒绝」三层：
 * <ol>
 *   <li>结构：必须解析成单条 {@link Select}，不是 SELECT 一律拒绝（含 UNION 外的 DDL/DML）；</li>
 *   <li>对象：用 JSqlParser 遍历全部表引用，拒绝 information_schema/performance_schema/mysql/sys/
 *       pg_catalog 等系统 schema 与 {@code pg_*} 系统表——字符串黑名单靠反引号、注释、大小写即可绕过；</li>
 *   <li>函数：在解析器规范化后的 SQL 上匹配危险函数（文件读写、延时、加锁、外链、报错注入）；
 *       注释已被解析器丢弃，用注释把函数名拆开（SLEEP 中间插一段块注释）也绕不过。</li>
 * </ol>
 *
 * <p>为什么函数用「危险名单」而不是「全量白名单」：BI 图表存量 SQL 用到大量方言函数，
 * 全量白名单会直接打断生产报表；而真实攻击面（读文件/打延迟/拿锁/外链）是可枚举的小集合。
 */
@Slf4j
@Component
public class BiSqlValidator {
    /** 系统 schema：任何业务查询都不应触达 */
    private static final Set<String> FORBIDDEN_SCHEMAS = Set.of(
            "information_schema", "performance_schema", "mysql", "sys",
            "pg_catalog", "pg_toast", "pg_temp", "pg_information_schema");
    /** 危险函数：文件读写、延时探测、加锁、外链、报错注入（// by [GLM] CHB S5843：由单复杂正则拆为两段顺序匹配，先函数后语法，命中即拒绝语义不变） */
    private static final Pattern FORBIDDEN_FUNCTION_PATTERN = Pattern.compile(
            "\\b(LOAD_FILE|BENCHMARK|SLEEP|PG_SLEEP|PG_READ_FILE|PG_READ_BINARY_FILE|PG_LS_DIR"
                    + "|GET_LOCK|RELEASE_LOCK|MASTER_POS_WAIT|LO_IMPORT|LO_EXPORT|DBLINK"
                    + "|UPDATEXML|EXTRACTVALUE)\\s*\\(");
    /** 危险语法：写文件、LOAD DATA、锁定读——BI 查询是只读分析，带锁会把生产表锁住（B4-4 回归集补充） */
    private static final List<Pattern> FORBIDDEN_SYNTAX_PATTERNS = List.of(
            Pattern.compile("\\bINTO\\s+(OUTFILE|DUMPFILE)\\b"),
            Pattern.compile("\\bLOAD\\s+DATA\\b"),
            Pattern.compile("\\bFOR\\s+(UPDATE|SHARE|NO\\s+KEY\\s+UPDATE)\\b"),
            Pattern.compile("\\bLOCK\\s+IN\\s+SHARE\\s+MODE\\b"));
    /** 单条语句最大长度：超长 SQL 只可能是构造攻击或误用，直接拒绝 */
    private static final int MAX_SQL_LENGTH = 100_000;
    /** 标识符单段形状（字母数字下划线 $），配合 isSafeColumnName 逐段校验 // by [GLM] CHB */
    private static final Pattern IDENTIFIER_SEGMENT = Pattern.compile("[A-Za-z0-9_$]+");
    /**
     * 校验 SQL 语句安全性。
     *
     * @param sql 待校验的 SQL
     * @throws BusinessException SQL 不合法或包含危险操作
     */
    public void validate(String sql) {
        if (sql == null || sql.isBlank()) {
            throw new BusinessException("SQL 不能为空");
        }
        String trimmed = sql.trim();
        if (trimmed.length() > MAX_SQL_LENGTH) {
            throw new BusinessException("SQL 长度超过上限");
        }
        // 只容忍末尾一个分号；中间出现分号说明是多语句（解析器只会吃第一条，第二条被静默丢弃）
        String single = trimmed.endsWith(";") ? trimmed.substring(0, trimmed.length() - 1).trim() : trimmed;
        if (single.contains(";")) {
            log.warn("BI SQL 校验拒绝 - 包含多条语句: {}", truncate(sql));
            throw new BusinessException("SQL 不允许包含多条语句");
        }
        Statement stmt;
        try {
            stmt = CCJSqlParserUtil.parse(single);
        } catch (JSQLParserException e) {
            log.warn("BI SQL 解析失败: sql={}, error={}", truncate(sql), e.getMessage());
            throw new BusinessException("SQL 语法错误，无法解析");
        }
        if (!(stmt instanceof Select)) {
            log.warn("BI SQL 校验拒绝 - 非 SELECT 语句: type={}, sql={}",
                    stmt.getClass().getSimpleName(), truncate(sql));
            throw new BusinessException("仅允许 SELECT 查询语句");
        }
        // 解析器规范化后（注释/多余空白已归一）再做危险函数匹配，避免 /**/ 拆分绕过；
        // 字符串字面量先抹成空格再匹配，否则 WHERE remark LIKE '%for update%' 这类正常报表会被误杀
        String normalized = " " + maskStringLiterals(stmt.toString()).toUpperCase(Locale.ROOT)
                .replaceAll("\\s+", " ") + " ";
        rejectForbidden(normalized, sql);
        checkTables(stmt, sql);
        log.debug("BI SQL 校验通过: {}", truncate(sql));
    }
    /** 危险函数/语法两段顺序匹配（先函数后语法，与原单正则的备选顺序一致），命中即拒绝 */
    private void rejectForbidden(String normalized, String rawSql) {
        var fnMatcher = FORBIDDEN_FUNCTION_PATTERN.matcher(normalized);
        if (fnMatcher.find()) {
            log.warn("BI SQL 校验拒绝 - 命中危险函数 {}: {}", fnMatcher.group(), truncate(rawSql));
            throw new BusinessException("SQL 包含不允许的函数或语法: " + fnMatcher.group().trim());
        }
        for (Pattern pattern : FORBIDDEN_SYNTAX_PATTERNS) {
            var syntaxMatcher = pattern.matcher(normalized);
            if (syntaxMatcher.find()) {
                log.warn("BI SQL 校验拒绝 - 命中危险语法 {}: {}", syntaxMatcher.group(), truncate(rawSql));
                throw new BusinessException("SQL 包含不允许的函数或语法: " + syntaxMatcher.group().trim());
            }
        }
    }
    /** 遍历 AST 中全部表引用（含子查询、JOIN、CTE），拒绝系统 schema 与 pg_* 系统表 */
    private void checkTables(Statement stmt, String rawSql) {
        List<String> tables;
        try {
            tables = new TablesNamesFinder().getTableList(stmt);
        } catch (Exception e) {
            // 遍历失败按不安全处理：宁可拒绝也不能放行未校验的表引用
            log.warn("BI SQL 表引用解析失败: sql={}, error={}", truncate(rawSql), e.getMessage());
            throw new BusinessException("SQL 结构无法校验，已拒绝执行");
        }
        if (tables == null) {
            return;
        }
        for (String raw : tables) {
            String cleaned = raw.replace("\"", "").replace("`", "").replace("[", "").replace("]", "").trim();
            if (cleaned.isEmpty()) {
                continue;
            }
            String[] parts = cleaned.split("\\.");
            String table = parts[parts.length - 1].toLowerCase(Locale.ROOT);
            String schema = parts.length > 1 ? parts[parts.length - 2].toLowerCase(Locale.ROOT) : "";
            if (FORBIDDEN_SCHEMAS.contains(schema)) {
                log.warn("BI SQL 校验拒绝 - 访问系统 schema {}: {}", schema, truncate(rawSql));
                throw new BusinessException("不允许访问系统库: " + schema);
            }
            if (table.startsWith("pg_") || table.startsWith("sql_")) {
                log.warn("BI SQL 校验拒绝 - 访问系统表 {}: {}", table, truncate(rawSql));
                throw new BusinessException("不允许访问系统表: " + table);
            }
        }
    }
    /**
     * 把单引号字符串字面量替换成等长的空格，避免把字面量内容当成 SQL 语法匹配。
     * 只处理单引号（标准 SQL 字符串），双引号/反引号是标识符，必须保留给表名校验。
     * // by [GLM] CHB Sonar S127/S135：for 改 while 消循环内计数器赋值与多重 continue
     */
    private String maskStringLiterals(String sql) {
        if (sql == null || sql.indexOf('\'') < 0) {
            return sql;
        }
        char[] chars = sql.toCharArray();
        boolean inLiteral = false;
        int i = 0;
        while (i < chars.length) {
            if (chars[i] == '\'') {
                if (inLiteral && i + 1 < chars.length && chars[i + 1] == '\'') {
                    // 连续两个单引号是转义，不改变状态
                    chars[i] = ' ';
                    chars[i + 1] = ' ';
                    i += 2;
                } else {
                    inLiteral = !inLiteral;
                    chars[i] = ' ';
                    i++;
                }
            } else {
                if (inLiteral) {
                    chars[i] = ' ';
                }
                i++;
            }
        }
        return new String(chars);
    }
    private String truncate(String sql) {
        return sql.length() > 200 ? sql.substring(0, 200) + "..." : sql;
    }
    // ==================== SEC-010 计算字段表达式 AST 白名单 ====================
    /**
     * 计算字段允许的标量函数白名单。
     * 延时（SLEEP/BENCHMARK/PG_SLEEP）、文件（LOAD_FILE）、系统/信息（USER/DATABASE/VERSION）、
     * 报错注入（EXTRACTVALUE/UPDATEXML）等危险函数不在白名单内被一律拒绝。
     * // by [GLM] CHB SEC-010
     */
    private static final Set<String> CALC_FUNCTIONS = Set.of(
            "ABS", "CEILING", "FLOOR", "ROUND", "COALESCE", "IFNULL", "NULLIF",
            "CONCAT", "LOWER", "UPPER", "TRIM", "SUBSTRING", "LENGTH", "CHAR_LENGTH",
            "REPLACE", "LEFT", "RIGHT", "DATE_FORMAT", "STR_TO_DATE",
            "YEAR", "MONTH", "DAY", "NOW", "CURDATE", "DATEDIFF", "TIMESTAMPDIFF", "IF");
    /** TimeKeyExpression（CURRENT_DATE 等无括号关键字表达式）白名单 */
    private static final Set<String> CALC_TIME_KEYS = Set.of(
            "CURRENT_DATE", "CURRENT_TIME", "CURRENT_TIMESTAMP", "LOCALTIME", "LOCALTIMESTAMP");
    /**
     * SEC-010：计算字段表达式白名单校验（替代原 contains 黑名单）。
     *
     * <p>计算字段表达式会被内联进 {@code SELECT (<expr>) FROM ...}，原黑名单（关键字 substring 匹配）
     * 存在绕过样本：{@code ( select\n 1)} 换行拆词、注释拆分、大小写混淆等。现改为 JSqlParser 把
     * 表达式解析为 AST 后按节点类型白名单递归校验：
     * <ul>
     *   <li>允许：列引用（解引号后须为标识符形状）、白名单标量函数、字面量、括号、正负号、
     *       算术/比较/逻辑运算、CASE 表达式、BETWEEN/IN/IS NULL；</li>
     *   <li>拒绝：子查询（含 {@code ( select 1)} 换行绕过样本）、白名单外函数、系统变量、
     *       引号注入形状的列名；</li>
     *   <li>解析失败一律拒绝（fail-closed）。</li>
     * </ul>
     */
    public void validateCalcExpression(String expression) {
        if (expression == null || expression.isBlank()) {
            throw new BusinessException("表达式不能为空");
        }
        if (expression.length() > 2000) {
            throw new BusinessException("表达式过长（上限 2000 字符）");
        }
        Expression ast;
        try {
            // allowPartialParse=false：表达式后跟任何垃圾内容（如 "; DROP ..."）都拒绝
            ast = CCJSqlParserUtil.parseExpression(expression, false);
        } catch (JSQLParserException | net.sf.jsqlparser.parser.TokenMgrException e) {
            // 词法层畸形输入抛 TokenMgrException（Error 系），一并收口保证 fail-closed
            log.warn("计算字段表达式解析失败: expr={}, error={}", truncate(expression), e.getMessage());
            throw new BusinessException("表达式语法错误，无法解析");
        }
        checkCalcNode(ast, expression);
        log.debug("计算字段表达式校验通过: {}", truncate(expression));
    }
    /** 按节点类型白名单递归校验表达式 AST；未白名单节点（含子查询）一律拒绝 */
    private void checkCalcNode(Expression expr, String raw) {
        if (expr == null) {
            throw new BusinessException("表达式包含不允许的成分");
        }
        if (isCalcLiteral(expr)) {
            return;
        }
        if (expr instanceof Column col) {
            checkCalcColumn(col, raw);
            return;
        }
        if (expr instanceof Function fn) {
            checkCalcFunction(fn, raw);
            return;
        }
        if (checkCalcUnaryWrapper(expr, raw)) {
            return;
        }
        if (expr instanceof CaseExpression ce) {
            checkCalcCase(ce, raw);
            return;
        }
        if (checkCalcComposite(expr, raw)) {
            return;
        }
        // 子查询（ParenthesedSelect/LateralSubSelect）与一切未白名单节点：拒绝
        log.warn("计算字段表达式拒绝 - 未白名单 AST 节点: node={}, expr={}",
                expr.getClass().getSimpleName(), truncate(raw));
        throw new BusinessException("表达式包含不允许的成分: " + expr.getClass().getSimpleName());
    }
    /** S1541 拆分辅助：复合表达式（二元/区间/空值/IN/列表/时间键）递归校验。 // by [GLM] CHB */
    private boolean checkCalcComposite(Expression expr, String raw) {
        // 算术（+ - * / %）、比较（= <> > >= < <=）、逻辑（AND/OR）、字符串拼接 || 等二元运算
        if (expr instanceof BinaryExpression be) {
            checkCalcNode(be.getLeftExpression(), raw);
            checkCalcNode(be.getRightExpression(), raw);
            return true;
        }
        if (expr instanceof Between bt) {
            checkCalcNode(bt.getLeftExpression(), raw);
            checkCalcNode(bt.getBetweenExpressionStart(), raw);
            checkCalcNode(bt.getBetweenExpressionEnd(), raw);
            return true;
        }
        if (expr instanceof IsNullExpression isNull) {
            checkCalcNode(isNull.getLeftExpression(), raw);
            return true;
        }
        // IN 列表：右侧子查询（ParenthesedSelect）不在白名单，走 default 拒绝
        if (expr instanceof InExpression in) {
            checkCalcNode(in.getLeftExpression(), raw);
            checkCalcNode(in.getRightExpression(), raw);
            return true;
        }
        // IN (1, 2, 3) 等字面量列表
        if (expr instanceof ExpressionList<?> list) {
            for (Expression item : list) {
                checkCalcNode(item, raw);
            }
            return true;
        }
        if (expr instanceof TimeKeyExpression tke) {
            checkCalcTimeKey(tke);
            return true;
        }
        return false;
    }
    /** 字面量：整数/小数/字符串/日期/时间戳/NULL（S1067 条件链拆分） */
    private static boolean isCalcLiteral(Expression expr) {
        return expr instanceof LongValue || expr instanceof DoubleValue || expr instanceof StringValue
                || isCalcLiteralTemporalOrEmpty(expr);
    }

    /** 字面量中的日期/时间戳/NULL 判定 */
    private static boolean isCalcLiteralTemporalOrEmpty(Expression expr) {
        return expr instanceof DateValue || expr instanceof TimestampValue || expr instanceof NullValue;
    }
    /** 括号/正负号/NOT 单子节点包装：递归校验其唯一子表达式；命中返回 true // by [GLM] CHB S3776 提取 */
    private boolean checkCalcUnaryWrapper(Expression expr, String raw) {
        if (expr instanceof Parenthesis p) {
            checkCalcNode(p.getExpression(), raw);
            return true;
        }
        if (expr instanceof SignedExpression se) {
            checkCalcNode(se.getExpression(), raw);
            return true;
        }
        if (expr instanceof NotExpression ne) {
            checkCalcNode(ne.getExpression(), raw);
            return true;
        }
        return false;
    }
    /** CASE 表达式：SWITCH/WHEN/THEN/ELSE 各分支逐一递归校验 // by [GLM] CHB S3776 提取 */
    private void checkCalcCase(CaseExpression ce, String raw) {
        if (ce.getSwitchExpression() != null) {
            checkCalcNode(ce.getSwitchExpression(), raw);
        }
        if (ce.getWhenClauses() == null || ce.getWhenClauses().isEmpty()) {
            throw new BusinessException("表达式 CASE 缺少 WHEN 子句");
        }
        for (WhenClause wc : ce.getWhenClauses()) {
            checkCalcNode(wc.getWhenExpression(), raw);
            checkCalcNode(wc.getThenExpression(), raw);
        }
        if (ce.getElseExpression() != null) {
            checkCalcNode(ce.getElseExpression(), raw);
        }
    }
    /** TimeKeyExpression（CURRENT_DATE 等无括号关键字）白名单校验 */
    private void checkCalcTimeKey(TimeKeyExpression tke) {
        String name = tke.getStringValue() == null ? "" : tke.getStringValue().trim().toUpperCase(Locale.ROOT);
        if (!CALC_TIME_KEYS.contains(name)) {
            throw new BusinessException("表达式包含不允许的关键字: " + name);
        }
    }
    /** 函数白名单：函数名不在 CALC_FUNCTIONS 即拒绝（含 SLEEP/USER/DATABASE/VERSION 等），参数递归校验 */
    private void checkCalcFunction(Function fn, String raw) {
        String name = fn.getName() == null ? "" : fn.getName().trim().toUpperCase(Locale.ROOT);
        if (!CALC_FUNCTIONS.contains(name)) {
            log.warn("计算字段表达式拒绝 - 函数不在白名单: function={}, expr={}", name, truncate(raw));
            throw new BusinessException("表达式包含不允许的函数: " + name);
        }
        if (fn.getParameters() != null) {
            checkCalcNode((Expression) fn.getParameters(), raw);
        }
        if (fn.getNamedParameters() != null) {
            checkCalcNode((Expression) fn.getNamedParameters(), raw);
        }
    }
    /** 列名校验：解反引号/双引号/方括号后必须仍为标识符形状，拒绝引号注入形状 */
    private void checkCalcColumn(Column col, String raw) {
        String name = col.getColumnName();
        if (name != null && name.length() >= 2) {
            char first = name.charAt(0);
            char last = name.charAt(name.length() - 1);
            if (isBracketWrapped(first, last)) {
                name = name.substring(1, name.length() - 1);
            }
        }
        if (!isSafeColumnName(name)) {
            log.warn("计算字段表达式拒绝 - 列名形状非法: column={}, expr={}", col.getColumnName(), truncate(raw));
            throw new BusinessException("表达式包含非法列名");
        }
    }
    /** S1067 拆分辅助：列名是否被反引号/双引号/方括号包裹。 // by [GLM] CHB */
    private static boolean isBracketWrapped(char first, char last) {
        return (first == '`' && last == '`') || (first == '"' && last == '"') || (first == '[' && last == ']');
    }
    /**
     * 列名形状：a / a.b.c 形式，各段仅字母数字下划线 $。
     * // by [GLM] CHB Sonar S5998：原单正则 {@code [A-Za-z0-9_$]+(\.[A-Za-z0-9_$]+)*}
     * 的嵌套重复在超长输入下（matches 全串匹配逐段递归）可致 StackOverflowError，
     * 拆为按 "." 分段后逐段校验，语义等价（空段/空串/首尾点均拒绝）。
     */
    private static boolean isSafeColumnName(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        for (String segment : name.split("\\.", -1)) {
            if (segment.isEmpty() || !IDENTIFIER_SEGMENT.matcher(segment).matches()) {
                return false;
            }
        }
        return true;
    }
    /**
     * SEC-010：外层 SQL 是否已带 LIMIT（JSqlParser AST 判定）。
     *
     * <p>原 {@code upperSql.contains(" LIMIT ")} 文本判断会被子查询/CTE 内部的 LIMIT 骗过
     * （如 {@code SELECT * FROM t WHERE id IN (SELECT id FROM u LIMIT 5)}），外层实际未限时。
     * UNION 语句的尾随 LIMIT 被 JSqlParser 挂在最后一个子 SELECT 上，视为整体已限
     * （MySQL 语义：尾随 LIMIT 作用于 UNION 全集）。
     * 解析失败返回 false（fail-safe：调用方会追加外层 LIMIT）。
     */
    public static boolean hasOuterLimit(String sql) {
        try {
            Statement stmt = CCJSqlParserUtil.parse(sql);
            if (!(stmt instanceof Select select)) {
                return false;
            }
            if (select.getLimit() != null) {
                return true;
            }
            if (stmt instanceof net.sf.jsqlparser.statement.select.SetOperationList setOp) {
                var selects = setOp.getSelects();
                return !selects.isEmpty()
                        && selects.get(selects.size() - 1).getLimit() != null;
            }
            return false;
        } catch (net.sf.jsqlparser.parser.TokenMgrException | JSQLParserException e) {
            return false;
        }
    }

    /**
     * 语义层 SQL AST 校验：在标准 {@link #validate(String)} 基础上，提取语句中全部物理表名（排除 CTE 别名），
     * 断言每张物理表均属于本次授权数据集的物理表白名单集合。
     */
    public void validateWithAllowedTables(String sql, Set<String> allowedPhysicalTables) {
        validate(sql);
        if (allowedPhysicalTables == null || allowedPhysicalTables.isEmpty()) {
            throw new BusinessException(403, "缺少授权物理表白名单，拒绝执行");
        }
        String trimmed = sql.trim();
        String single = trimmed.endsWith(";") ? trimmed.substring(0, trimmed.length() - 1).trim() : trimmed;
        Statement stmt;
        try {
            stmt = CCJSqlParserUtil.parse(single);
        } catch (JSQLParserException e) {
            throw new BusinessException("SQL 语法错误，无法解析");
        }
        Set<String> cteAliases = new java.util.HashSet<>();
        if (stmt instanceof Select select && select.getWithItemsList() != null) {
            for (var item : select.getWithItemsList()) {
                if (item != null && item.getAlias() != null && item.getAlias().getName() != null) {
                    cteAliases.add(stripQuotes(item.getAlias().getName()).toLowerCase(Locale.ROOT));
                }
            }
        }
        Set<String> normalizedAllowed = new java.util.HashSet<>();
        Set<String> allowedShortNames = new java.util.HashSet<>();
        for (String tbl : allowedPhysicalTables) {
            if (tbl == null || tbl.isBlank()) {
                continue;
            }
            String norm = stripQuotes(tbl).toLowerCase(Locale.ROOT);
            normalizedAllowed.add(norm);
            String[] parts = norm.split("\\.");
            allowedShortNames.add(parts[parts.length - 1]);
        }
        List<String> tables;
        try {
            tables = new TablesNamesFinder().getTableList(stmt);
        } catch (Exception e) {
            throw new BusinessException("SQL 结构无法校验，已拒绝执行");
        }
        if (tables == null || tables.isEmpty()) {
            throw new BusinessException(403, "SQL 未引用任何授权物理表");
        }
        for (String raw : tables) {
            String cleaned = stripQuotes(raw).toLowerCase(Locale.ROOT);
            if (cleaned.isEmpty()) {
                continue;
            }
            if (!cleaned.contains(".") && cteAliases.contains(cleaned)) {
                continue;
            }
            boolean permitted = normalizedAllowed.contains(cleaned)
                    || (!cleaned.contains(".") && allowedShortNames.contains(cleaned));
            if (!permitted) {
                log.warn("语义层 SQL 校验拒绝 - 未授权物理表 {}: {}", raw, truncate(sql));
                throw new BusinessException(403, "SQL 包含未授权物理表: " + raw);
            }
        }
    }

    /**
     * 语义元数据表达式安全校验：禁止分号、注释符、DDL/DML 及任何子查询（SELECT/EXISTS/UNION）。
     */
    public static void validateSemanticExpression(String expr, String fieldLabel, boolean isFilterExpr) {
        if (expr == null || expr.isBlank()) {
            return;
        }
        String trimmed = expr.trim();
        if (trimmed.contains(";") || trimmed.contains("--") || trimmed.contains("/*") || trimmed.contains("*/")) {
            throw new BusinessException(400, fieldLabel + " 包含非法注释或分号字符");
        }
        String upper = trimmed.toUpperCase(Locale.ROOT);
        if (Pattern.compile("\\b(SELECT|EXISTS|UNION|INSERT|UPDATE|DELETE|DROP|ALTER|TRUNCATE|CREATE|GRANT|REVOKE|INTO\\s+OUTFILE|INTO\\s+DUMPFILE|LOAD_FILE|SLEEP|BENCHMARK)\\b").matcher(upper).find()) {
            throw new BusinessException(400, fieldLabel + " 禁止包含子查询、DDL/DML 或危险关键字");
        }
        String probeSql = isFilterExpr
                ? "SELECT 1 FROM `_sem_probe_` WHERE (" + trimmed + ")"
                : "SELECT (" + trimmed + ") FROM `_sem_probe_`";
        try {
            Statement parsed = CCJSqlParserUtil.parse(probeSql);
            if (!(parsed instanceof Select)) {
                throw new BusinessException(400, fieldLabel + " 语法非法");
            }
            List<String> refs = new TablesNamesFinder().getTableList(parsed);
            if (refs != null) {
                for (String ref : refs) {
                    if (!"_sem_probe_".equalsIgnoreCase(stripQuotes(ref))) {
                        throw new BusinessException(400, fieldLabel + " 禁止引用外部表或子查询");
                    }
                }
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(400, fieldLabel + " SQL 表达式语法非法: " + ex.getMessage());
        }
    }

    private static String stripQuotes(String identifier) {
        if (identifier == null) {
            return "";
        }
        return identifier.replace("\"", "").replace("`", "").replace("[", "").replace("]", "").trim();
    }
}
