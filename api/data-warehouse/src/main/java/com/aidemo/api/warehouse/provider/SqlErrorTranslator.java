// by [GLM] ZR
// by [GLM] CHB - Sonar S3776/S1192：translate 按错误族提取私有方法（分支语义与顺序不变）、"does not exist" 提常量
package com.aidemo.api.warehouse.provider;
/**
 * SQL 执行报错翻译器：把数据库原始报错翻译为"友好结论 + 修复建议 + 原始信息"三段式中文提示。
 *
 * <p>覆盖 MySQL / PostgreSQL / OpenGauss / Doris 四类方言的高频错误。命中返回友好文案
 * （末尾保留原始报错便于排查），未命中返回 null（调用方沿用原始信息）。</p>
 */
public final class SqlErrorTranslator {
    private SqlErrorTranslator() {
    }
    /** 对象缺失类报错的关键字（S1192） */
    private static final String DOES_NOT_EXIST = "does not exist";
    /**
     * 翻译查询执行报错
     *
     * @param dialect 数据源类型（mysql/postgresql/opengauss/doris）
     * @param raw     原始报错全文
     * @return 友好消息；null = 无命中
     */
    public static String translate(String dialect, String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String d = dialect == null ? "" : dialect.toLowerCase();
        String e = raw.toLowerCase();
        // by [GLM] CHB S1541：翻译链拆入 firstTranslated，主方法只做入参校验
        return firstTranslated(e, raw, d);
    }

    /** 依序尝试各错误族翻译，返回首个命中；全不命中回退行形状翻译 // by [GLM] CHB S1541 提取 */
    private static String firstTranslated(String e, String raw, String d) {
        boolean pgLike = d.contains("postgres") || d.contains("opengauss") || d.contains("gauss");
        String translated = translateObjectMissing(e, raw);
        if (translated != null) {
            return translated;
        }
        translated = translateSyntaxError(e, raw, pgLike);
        if (translated != null) {
            return translated;
        }
        translated = translateDuplicateKey(e, raw);
        if (translated != null) {
            return translated;
        }
        translated = translateTypeMismatch(e, raw);
        if (translated != null) {
            return translated;
        }
        translated = translateGroupBy(e, raw);
        if (translated != null) {
            return translated;
        }
        translated = translateConnectionOrPermission(e, raw);
        if (translated != null) {
            return translated;
        }
        return translateRowShape(e, raw);
    }
    /** 对象不存在（大小写/schema 两类高频误因分别提示）// by [GLM] CHB S3776 提取 */
    private static String translateObjectMissing(String e, String raw) {
        if (e.contains("relation") && e.contains(DOES_NOT_EXIST)) {
            String t = extractQuoted(e, "relation");
            String hint = t != null && hasUppercase(t)
                    ? "表名「" + t + "」存在大小写字母：OpenGauss/PG 对未加引号的标识符会折叠为小写，请用双引号引用，如 select * from \"" + t + "\"；"
                    : "请确认表名与所在 schema 是否正确；";
            return "表或视图不存在（" + (t != null ? t : "对象名") + "）：" + hint
                    + " 原始报错: " + raw;
        }
        // by [GLM] ZR（问题50：函数不存在分支——典型为 MySQL 专用函数跑在 PG/openGauss 上；
        //按需求该分支不带原始报错，避免数据库内部签名信息直接透出给终端用户。
        //e2e 实测修正：必须放在 column 分支之前——PG 的函数报错尾部常带 "Where: referenced column: xxx"，
        //列分支的 contains("column") 会先命中导致误翻译成"列不存在"；列报错永远不会含 "function xxx does not exist"，
        //用 "function" 关键字前移判定无歧义）
        if (e.contains("function") && e.contains(DOES_NOT_EXIST)) {
            return "函数不存在：当前数据源不支持该函数（可能是 MySQL 专用函数），请改用对应方言的函数";
        }
        if (e.contains("column") && e.contains(DOES_NOT_EXIST)) {
            return "列不存在：请检查列名拼写与大小写（OpenGauss/PG 引号建表后列名大小写敏感，需用双引号引用），"
                    + "原始报错: " + raw;
        }
        return null;
    }
    /** 语法错误（含反引号方言误用识别） */
    private static String translateSyntaxError(String e, String raw, boolean pgLike) {
        if (!e.contains("syntax error at or near") && !e.contains("syntax error")) {
            return null;
        }
        String near = extractQuoted(e, "near") != null ? "，出错位置附近: " + extractQuoted(e, "near") : "";
        if (e.contains("``") || raw.contains("`")) {
            return "SQL 语法错误" + near + "：检测到反引号——" + (pgLike ? "PostgreSQL/OpenGauss 不支持 ` 反引号，标识符请改用双引号 \"…\"" : "请检查反引号与引号配对")
                    + " 原始报错: " + raw;
        }
        return "SQL 语法错误" + near + "：请检查关键字拼写、逗号/括号配对、引号闭合。 原始报错: " + raw;
    }
    /** 唯一键/重复 */
    private static String translateDuplicateKey(String e, String raw) {
        if (!e.contains("duplicate entry") && !e.contains("duplicate key value")) {
            return null;
        }
        String key = extractQuoted(e, "for key");
        return "唯一键冲突（数据重复）：违反唯一约束" + (key != null ? " " + key : "")
                + "，请去除重复数据或调整唯一键。 原始报错: " + raw;
    }
    /** 类型问题 */
    private static String translateTypeMismatch(String e, String raw) {
        // by [GLM] CHB S1067：条件拆为两个判定辅助，单表达式运算符 ≤3
        if (isTypeMismatchSyntax(e) || isTypeMismatchLength(e)) {
            return "数据类型不匹配：某列的值无法按列类型解析（如文本转数字/日期格式非法/长度超限），请检查待写入或比较的数据格式。 原始报错: " + raw;
        }
        return null;
    }

    /** 类型不匹配-解析失败族（语法/格式类关键词） */
    private static boolean isTypeMismatchSyntax(String e) {
        return e.contains("invalid input syntax for type") || e.contains("truncated incorrect") || e.contains("incorrect datetime value");
    }

    /** 类型不匹配-长度超限族 */
    private static boolean isTypeMismatchLength(String e) {
        return e.contains("data too long") || e.contains("value too long");
    }
    /** 聚合/分组 */
    private static String translateGroupBy(String e, String raw) {
        if (e.contains("must appear in the group by") || e.contains("aggregate functions are not allowed")
                || e.contains("isn't in GROUP BY")) {
            return "聚合/分组错误：SELECT 中的非聚合列必须出现在 GROUP BY 中（或改用聚合函数包裹）。 原始报错: " + raw;
        }
        return null;
    }
    /** 连接/权限 */
    private static String translateConnectionOrPermission(String e, String raw) {
        if (e.contains("access denied")) {
            return "数据库账号或密码错误（Access denied），请核对数据源配置的用户名与密码。 原始报错: " + raw;
        }
        if (e.contains("permission denied")) {
            return "数据库权限不足：当前账号无该对象的访问权限，请联系 DBA 授权。 原始报错: " + raw;
        }
        if (e.contains("connection refused") || e.contains("communications link failure") || e.contains("connection timed out")) {
            return "无法连接到数据库主机：请确认地址/端口可达、防火墙已放行（本错误与 SQL 写法无关）。 原始报错: " + raw;
        }
        if (e.contains("unknown database") || e.contains("database " + DOES_NOT_EXIST)) {
            return "数据库不存在：请核对数据源配置中的库名（注意大小写）。 原始报错: " + raw;
        }
        return null;
    }
    /** 行数/列数/锁 */
    private static String translateRowShape(String e, String raw) {
        if (e.contains("column count doesn't match") || e.contains("insert has more expressions")) {
            return "INSERT 列数与值数量不一致，请核对列清单与 VALUES 一一对应。 原始报错: " + raw;
        }
        if (e.contains("lock wait timeout") || e.contains("deadlock found")) {
            return "锁等待超时或死锁：该行数据正被其他事务占用，请稍后重试或排查长事务。 原始报错: " + raw;
        }
        return null;
    }
    /** 提取带引号的错误对象名（relation "x" / near "x" / for key "x"） */
    private static String extractQuoted(String e, String keyword) {
        int k = e.indexOf(keyword);
        if (k < 0) {
            return null;
        }
        int q1 = e.indexOf('"', k + keyword.length());
        if (q1 < 0) {
            return null;
        }
        int q2 = e.indexOf('"', q1 + 1);
        return q2 < 0 ? null : e.substring(q1 + 1, q2);
    }
    private static boolean hasUppercase(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (Character.isUpperCase(s.charAt(i))) {
                return true;
            }
        }
        return false;
    }
}
